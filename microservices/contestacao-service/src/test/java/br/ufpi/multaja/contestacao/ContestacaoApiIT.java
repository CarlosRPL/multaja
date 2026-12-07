package br.ufpi.multaja.contestacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.ufpi.multaja.contestacao.client.NotificacaoGateway;
import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Dispute lifecycle through the HTTP layer on real PostgreSQL 17 with the real Flyway migrations and
 * ddl-auto=validate (QUAL-02). The remote notificacao-service wrapper is a mock; only the database is real. This class
 * owns notification ids 9100-9199 (ContestacaoRollbackIT uses 9000+ in its own container). Skipped (never failed)
 * where no Docker daemon is reachable.
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class ContestacaoApiIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NotificacaoGateway gateway;

    @BeforeEach
    void stubRemote() {
        doNothing().when(gateway).contestar(anyLong(), anyLong());
        doNothing().when(gateway).encerrar(anyLong());
    }

    @AfterEach
    void cleanTestRows() {
        jdbc.update("delete from contestacao where notificacao_id between 9100 and 9199");
    }

    private long submit(long notificacaoId, String texto) throws Exception {
        String body = mvc.perform(post("/api/contestacoes").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO")
                        .content("{\"notificacaoId\":" + notificacaoId + ",\"texto\":\"" + texto + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AGUARDANDO_ANALISE"))
                .andExpect(jsonPath("$.texto").value(texto))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    @Test
    void ownerSubmitsThenAdminAccepts() throws Exception {
        long id = submit(9100, "Não fui eu.");

        mvc.perform(post("/api/contestacoes").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO")
                        .content("{\"notificacaoId\":9100,\"texto\":\"De novo.\"}"))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/contestacoes/notificacao/9100").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGUARDANDO_ANALISE"));
        mvc.perform(get("/api/contestacoes/notificacao/9100").header("X-User-Id", "3").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/contestacoes/" + id + "/aceitar").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACEITA"))
                .andExpect(jsonPath("$.justificativa").value((Object) null))
                .andExpect(jsonPath("$.dataAnalise").isNotEmpty());

        mvc.perform(post("/api/contestacoes/" + id + "/aceitar").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isConflict());

        verify(gateway, times(1)).contestar(9100L, 2L);
        verify(gateway, times(1)).encerrar(9100L);
    }

    @Test
    void blankRejectionIs400AndAValidOneRejects() throws Exception {
        long id = submit(9101, "Contesto.");

        for (String invalid : new String[] {"{\"justificativa\":\"   \"}", "{}"}) {
            mvc.perform(post("/api/contestacoes/" + id + "/rejeitar").contentType(MediaType.APPLICATION_JSON)
                            .header("X-User-Id", "1").header("X-User-Role", "ADMIN").content(invalid))
                    .andExpect(status().isBadRequest());
        }

        mvc.perform(post("/api/contestacoes/" + id + "/rejeitar").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", "1").header("X-User-Role", "ADMIN")
                        .content("{\"justificativa\":\"Câmeras confirmam a infração.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJEITADA"))
                .andExpect(jsonPath("$.justificativa").value("Câmeras confirmam a infração."));
    }

    @Test
    void openApiDocumentListsOnlyApiPaths() throws Exception {
        String doc = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"))
                .andExpect(jsonPath("$.paths['/api/contestacoes/{id}/rejeitar']").exists())
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> paths = JsonPath.read(doc, "$.paths");
        assertThat(paths.keySet()).isNotEmpty().noneMatch(p -> p.contains("/internal"));
    }
}
