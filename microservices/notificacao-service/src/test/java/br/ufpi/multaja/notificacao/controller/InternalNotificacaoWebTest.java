package br.ufpi.multaja.notificacao.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.ufpi.multaja.notificacao.service.NotificacaoService;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.GlobalControllerExceptionHandler;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.UnprocessableEntityException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Pins the HTTP contract of the in-network endpoints: no identity headers, 204/400/404/409/422. */
@WebMvcTest(controllers = InternalNotificacaoController.class)
@Import(GlobalControllerExceptionHandler.class)
class InternalNotificacaoWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean NotificacaoService service;

    ResultActions contestar(String id, String body) throws Exception {
        return mvc.perform(post("/internal/notificacoes/" + id + "/contestar")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void contestarWithoutIdentityHeadersIs204AndCallsTheService() throws Exception {
        contestar("7", "{\"proprietarioId\":2}").andExpect(status().isNoContent());

        verify(service).contestar(7L, 2L);
    }

    @Test
    void contestarWithMissingOwnerIs400AndNeverCallsTheService() throws Exception {
        contestar("7", "{}").andExpect(status().isBadRequest());

        verify(service, never()).contestar(anyLong(), any());
    }

    @Test
    void contestarWithMalformedBodyIs400AndNeverCallsTheService() throws Exception {
        contestar("7", "{not json").andExpect(status().isBadRequest());

        verify(service, never()).contestar(anyLong(), any());
    }

    @Test
    void contestarMapsDomainExceptionsToTheirStatusWithTheMessage() throws Exception {
        doThrow(new NotFoundException("Notificação não encontrada.")).when(service).contestar(1L, 2L);
        doThrow(new ConflictException("Esta notificação já foi contestada.")).when(service).contestar(2L, 2L);
        doThrow(new UnprocessableEntityException("O prazo para contestar terminou em 02/12/2026."))
                .when(service).contestar(3L, 2L);

        contestar("1", "{\"proprietarioId\":2}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Notificação não encontrada."));
        contestar("2", "{\"proprietarioId\":2}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Esta notificação já foi contestada."));
        contestar("3", "{\"proprietarioId\":2}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.message").value("O prazo para contestar terminou em 02/12/2026."));
    }

    @Test
    void encerrarIs204AndCallsTheService() throws Exception {
        mvc.perform(post("/internal/notificacoes/7/encerrar")).andExpect(status().isNoContent());

        verify(service).encerrar(7L);
    }

    @Test
    void encerrarOnAPendingNotificationIs409() throws Exception {
        doThrow(new ConflictException("A notificação não possui contestação em aberto.")).when(service).encerrar(8L);

        mvc.perform(post("/internal/notificacoes/8/encerrar"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A notificação não possui contestação em aberto."));
    }

    @Test
    void nonNumericIdIs400() throws Exception {
        mvc.perform(post("/internal/notificacoes/abc/encerrar")).andExpect(status().isBadRequest());
    }
}
