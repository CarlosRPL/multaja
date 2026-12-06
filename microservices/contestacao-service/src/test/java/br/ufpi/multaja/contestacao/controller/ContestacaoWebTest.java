package br.ufpi.multaja.contestacao.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.ufpi.multaja.api.contestacao.ContestacaoDto;
import br.ufpi.multaja.api.contestacao.StatusContestacao;
import br.ufpi.multaja.contestacao.service.ContestacaoService;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.GlobalControllerExceptionHandler;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import br.ufpi.multaja.util.UnprocessableEntityException;
import br.ufpi.multaja.util.UserContext;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Pins the service-side identity contract and the validation rules of the dispute endpoints: 200/201/400/401/403/404. */
@WebMvcTest(controllers = ContestacaoController.class)
@Import(GlobalControllerExceptionHandler.class)
class ContestacaoWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean ContestacaoService service;

    static ContestacaoDto dto(Long notificacaoId, Long proprietarioId) {
        return new ContestacaoDto(9L, notificacaoId, proprietarioId, "Não fui eu.",
                Instant.parse("2026-12-06T17:30:00.123Z"), StatusContestacao.AGUARDANDO_ANALISE, null, null);
    }

    static MockHttpServletRequestBuilder submit(String json, String userId, String role) {
        MockHttpServletRequestBuilder b = post("/api/contestacoes").contentType(MediaType.APPLICATION_JSON).content(json);
        if (userId != null) b = b.header("X-User-Id", userId).header("X-User-Role", role);
        return b;
    }

    static String body(long notificacaoId, String texto) {
        return "{\"notificacaoId\":" + notificacaoId + ",\"texto\":\"" + texto + "\"}";
    }

    @Test
    void submitAsOwnerIs201WithTheDtoAndCallsTheServiceWithTheHeaderId() throws Exception {
        when(service.contestar(7L, "Não fui eu.", 2L)).thenReturn(dto(7L, 2L));

        mvc.perform(submit(body(7, "Não fui eu."), "2", "PROPRIETARIO"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(9))
                .andExpect(jsonPath("$.notificacaoId").value(7))
                .andExpect(jsonPath("$.proprietarioId").value(2))
                .andExpect(jsonPath("$.status").value("AGUARDANDO_ANALISE"))
                .andExpect(jsonPath("$.justificativa").doesNotExist())
                .andExpect(jsonPath("$.dataAnalise").doesNotExist());
        verify(service).contestar(7L, "Não fui eu.", 2L);
    }

    @Test
    void anOwnerOrStatusInTheBodyIsIgnoredAndTheHeaderOwnerWins() throws Exception {
        when(service.contestar(anyLong(), anyString(), anyLong())).thenReturn(dto(7L, 2L));

        mvc.perform(submit("{\"notificacaoId\":7,\"texto\":\"Texto\",\"proprietarioId\":3,\"status\":\"ACEITA\"}",
                        "2", "PROPRIETARIO"))
                .andExpect(status().isCreated());

        ArgumentCaptor<Long> owner = ArgumentCaptor.forClass(Long.class);
        verify(service).contestar(eq(7L), eq("Texto"), owner.capture());
        org.assertj.core.api.Assertions.assertThat(owner.getValue()).isEqualTo(2L);
    }

    void assertRejected(String json) throws Exception {
        mvc.perform(submit(json, "2", "PROPRIETARIO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Requisição inválida."));
        verifyNoInteractions(service);
    }

    @Test
    void aBlankTextoIs400() throws Exception {
        assertRejected(body(7, "   "));
    }

    @Test
    void aMissingTextoIs400() throws Exception {
        assertRejected("{\"notificacaoId\":7}");
    }

    @Test
    void aMissingNotificacaoIdIs400() throws Exception {
        assertRejected("{\"texto\":\"Texto\"}");
    }

    @Test
    void aTextoOfTwoThousandAndOneCharactersIs400() throws Exception {
        assertRejected(body(7, "a".repeat(2001)));
    }

    @Test
    void malformedJsonIs400() throws Exception {
        assertRejected("{\"notificacaoId\":7,\"texto\":");
    }

    @Test
    void exactlyTwoThousandCharactersIsAccepted() throws Exception {
        String texto = "a".repeat(2000);
        when(service.contestar(7L, texto, 2L)).thenReturn(dto(7L, 2L));

        mvc.perform(submit(body(7, texto), "2", "PROPRIETARIO")).andExpect(status().isCreated());
    }

    @Test
    void submitAsAdminIs403AndTheServiceIsNeverCalled() throws Exception {
        mvc.perform(submit(body(7, "Texto"), "1", "ADMIN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        verify(service, never()).contestar(any(), any(), any());
    }

    @Test
    void submitWithoutIdentityHeadersIs401() throws Exception {
        mvc.perform(submit(body(7, "Texto"), null, null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        verify(service, never()).contestar(any(), any(), any());
    }

    @Test
    void aConflictFromTheServiceIs409WithItsMessage() throws Exception {
        when(service.contestar(1L, "Texto", 2L)).thenThrow(new ConflictException("Esta notificação já foi contestada."));

        mvc.perform(submit(body(1, "Texto"), "2", "PROPRIETARIO"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Esta notificação já foi contestada."));
    }

    @Test
    void anExpiredDeadlineFromTheServiceIs422WithItsMessage() throws Exception {
        when(service.contestar(2L, "Texto", 2L))
                .thenThrow(new UnprocessableEntityException("O prazo para contestar terminou em 01/12/2026."));

        mvc.perform(submit(body(2, "Texto"), "2", "PROPRIETARIO"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("O prazo para contestar terminou em 01/12/2026."));
    }

    @Test
    void aMissingNotificationFromTheServiceIs404() throws Exception {
        when(service.contestar(3L, "Texto", 2L)).thenThrow(new NotFoundException("Notificação não encontrada."));

        mvc.perform(submit(body(3, "Texto"), "2", "PROPRIETARIO"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Notificação não encontrada."));
    }

    @Test
    void anOutageFromTheServiceIs503() throws Exception {
        when(service.contestar(4L, "Texto", 2L))
                .thenThrow(new ServiceUnavailableException("Serviço de notificações indisponível, tente novamente."));

        mvc.perform(submit(body(4, "Texto"), "2", "PROPRIETARIO"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Serviço de notificações indisponível, tente novamente."));
    }

    @Test
    void readAsTheOwnerIs200() throws Exception {
        when(service.buscarPorNotificacao(eq(101L), any(UserContext.class))).thenReturn(dto(101L, 4L));

        mvc.perform(get("/api/contestacoes/notificacao/101").header("X-User-Id", "4").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificacaoId").value(101))
                .andExpect(jsonPath("$.proprietarioId").value(4));

        ArgumentCaptor<UserContext> ctx = ArgumentCaptor.forClass(UserContext.class);
        verify(service).buscarPorNotificacao(eq(101L), ctx.capture());
        org.assertj.core.api.Assertions.assertThat(ctx.getValue()).isEqualTo(new UserContext(4L, "PROPRIETARIO"));
    }

    @Test
    void readAsAdminIs200() throws Exception {
        when(service.buscarPorNotificacao(eq(101L), any(UserContext.class))).thenReturn(dto(101L, 4L));

        mvc.perform(get("/api/contestacoes/notificacao/101").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk());
    }

    @Test
    void aMissingOrForeignDisputeIs404WithTheSameMessage() throws Exception {
        when(service.buscarPorNotificacao(eq(5L), any(UserContext.class)))
                .thenThrow(new NotFoundException("Contestação não encontrada."));

        mvc.perform(get("/api/contestacoes/notificacao/5").header("X-User-Id", "3").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Contestação não encontrada."));
    }

    @Test
    void aNonNumericNotificationIdIs400() throws Exception {
        mvc.perform(get("/api/contestacoes/notificacao/abc").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Requisição inválida."));
        verifyNoInteractions(service);
    }

    @Test
    void readWithoutHeadersIs401() throws Exception {
        mvc.perform(get("/api/contestacoes/notificacao/101"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
}
