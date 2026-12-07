package br.ufpi.multaja.notificacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.ufpi.multaja.api.usuario.UnidadeDto;
import br.ufpi.multaja.notificacao.client.UsuarioGateway;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Registration, filters and owner isolation on real PostgreSQL 17 with the real Flyway migrations and
 * ddl-auto=validate (QUAL-02, NOTF-05). Only the remote usuario-service call is a mock. Rows persist across methods
 * (shared container, no rollback), so every assertion is an invariant, never a row count. Skipped (never failed)
 * where no Docker daemon is reachable.
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class NotificacaoApiIT {

    /** Yesterday in Fortaleza: never in the future for @PastOrPresent, whatever the host time zone. */
    static final LocalDate ONTEM = LocalDate.now(ZoneId.of("America/Fortaleza")).minusDays(1);

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired MockMvc mvc;
    @MockitoBean UsuarioGateway usuarioGateway;

    private static final String ADMIN_ID = "1";
    private static final String OWNER_ID = "2";

    @Test
    void adminRegistersThenFiltersByUnitAndStatus() throws Exception {
        when(usuarioGateway.buscarUnidade(1L)).thenReturn(new UnidadeDto(1L, "Apto 101", 2L));

        String body = mvc.perform(post("/api/notificacoes").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", ADMIN_ID).header("X-User-Role", "ADMIN")
                        .content("{\"unidadeId\":1,\"tipoInfracaoId\":1,\"descricao\":\"IT notificacao\","
                                + "\"dataOcorrencia\":\"" + ONTEM + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDENTE"))
                .andExpect(jsonPath("$.proprietarioId").value(2))
                .andExpect(jsonPath("$.unidadeCodigo").value("Apto 101"))
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(body, "$.id");

        mvc.perform(get("/api/notificacoes").param("unidadeId", "1")
                        .header("X-User-Id", ADMIN_ID).header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.unidadeId != 1)]", empty()))
                .andExpect(jsonPath("$[*].id", hasItem(id.intValue())));

        mvc.perform(get("/api/notificacoes").param("status", "PENDENTE")
                        .header("X-User-Id", ADMIN_ID).header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.status != 'PENDENTE')]", empty()))
                .andExpect(jsonPath("$[*].id", hasItem(id.intValue())));

        verify(usuarioGateway, times(1)).buscarUnidade(1L);
    }

    @Test
    void ownerSeesOnlyOwnNotifications() throws Exception {
        mvc.perform(get("/api/notificacoes/minhas").header("X-User-Id", OWNER_ID).header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", not(empty())))
                .andExpect(jsonPath("$[?(@.proprietarioId != 2)]", empty()));
    }

    @Test
    void foreignNotificationIs404LikeAMissingOne() throws Exception {
        String foreign = mvc.perform(get("/api/notificacoes/3")
                        .header("X-User-Id", OWNER_ID).header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String missing = mvc.perform(get("/api/notificacoes/999999")
                        .header("X-User-Id", OWNER_ID).header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        String foreignMessage = JsonPath.read(foreign, "$.message");
        String missingMessage = JsonPath.read(missing, "$.message");
        assertThat(foreignMessage).isNotBlank().isEqualTo(missingMessage);
    }

    @Test
    void ownerCannotUseTheAdminList() throws Exception {
        mvc.perform(get("/api/notificacoes").header("X-User-Id", OWNER_ID).header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isForbidden());
    }

    @Test
    void openApiDocumentListsOnlyApiPaths() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"))
                .andExpect(jsonPath("$.paths['/api/notificacoes/minhas']").exists())
                .andExpect(jsonPath("$.paths['/internal/notificacoes/{id}/contestar']").doesNotExist());
    }
}
