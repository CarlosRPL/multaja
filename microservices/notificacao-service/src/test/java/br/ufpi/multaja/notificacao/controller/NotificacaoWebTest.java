package br.ufpi.multaja.notificacao.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.ufpi.multaja.api.notificacao.NotificacaoDto;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.notificacao.entity.TipoInfracao;
import br.ufpi.multaja.notificacao.repository.TipoInfracaoRepository;
import br.ufpi.multaja.notificacao.service.NotificacaoService;
import br.ufpi.multaja.util.GlobalControllerExceptionHandler;
import br.ufpi.multaja.util.NotFoundException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Pins the service-side identity contract for the owner endpoints: X-User-Id / X-User-Role -> 200 / 401 / 403 / 404. */
@WebMvcTest(controllers = {NotificacaoController.class, TipoInfracaoController.class})
@Import(GlobalControllerExceptionHandler.class)
class NotificacaoWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean NotificacaoService service;
    @MockitoBean TipoInfracaoRepository tipoRepository;

    static NotificacaoDto dto(Long id, Long proprietarioId) {
        return new NotificacaoDto(id, 1L, "Apto 101", proprietarioId, 1L, "Barulho excessivo",
                "Som alto após as 22h.", LocalDate.of(2026, 12, 3), Instant.parse("2026-12-04T15:00:00Z"),
                StatusNotificacao.PENDENTE, false);
    }

    @Test
    void minhasAsOwnerCallsServiceWithTheHeaderId() throws Exception {
        when(service.listarMinhas(2L)).thenReturn(List.of(dto(1L, 2L)));

        mvc.perform(get("/api/notificacoes/minhas").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].proprietarioId").value(2))
                .andExpect(jsonPath("$[0].status").value("PENDENTE"))
                .andExpect(jsonPath("$[0].contestacaoEmAberto").value(false));
        verify(service).listarMinhas(2L);
    }

    @Test
    void minhasAsAdminIs403() throws Exception {
        mvc.perform(get("/api/notificacoes/minhas").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void minhasWithoutHeadersIs401() throws Exception {
        mvc.perform(get("/api/notificacoes/minhas"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void minhasWithNoNotificationsIs200WithEmptyArray() throws Exception {
        when(service.listarMinhas(4L)).thenReturn(List.of());

        mvc.perform(get("/api/notificacoes/minhas").header("X-User-Id", "4").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void byIdOfAnotherOwnersNotificationIs404() throws Exception {
        when(service.buscar(eq(1L), any())).thenThrow(new NotFoundException("Notificação não encontrada."));

        mvc.perform(get("/api/notificacoes/1").header("X-User-Id", "3").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Notificação não encontrada."));
    }

    @Test
    void byIdWithUnknownRoleIs403() throws Exception {
        mvc.perform(get("/api/notificacoes/1").header("X-User-Id", "3").header("X-User-Role", "FOO"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void byIdAsAdminIs200() throws Exception {
        when(service.buscar(eq(1L), any())).thenReturn(dto(1L, 2L));

        mvc.perform(get("/api/notificacoes/1").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.proprietarioId").value(2));
    }

    @Test
    void listWithBothFiltersAsAdminCallsServiceWithParsedValues() throws Exception {
        when(service.listar(1L, StatusNotificacao.PENDENTE)).thenReturn(List.of(dto(1L, 2L)));

        mvc.perform(get("/api/notificacoes").param("unidadeId", "1").param("status", "PENDENTE")
                        .header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].unidadeCodigo").value("Apto 101"));
        verify(service).listar(1L, StatusNotificacao.PENDENTE);
    }

    @Test
    void listWithoutParamsAsAdminCallsServiceWithNulls() throws Exception {
        when(service.listar(null, null)).thenReturn(List.of());

        mvc.perform(get("/api/notificacoes").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        verify(service).listar(null, null);
    }

    @Test
    void listAsOwnerIs403AndTheServiceIsNeverCalled() throws Exception {
        mvc.perform(get("/api/notificacoes").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        verify(service, never()).listar(any(), any());
    }

    @Test
    void unknownStatusValueIs400WithAnErrorBody() throws Exception {
        mvc.perform(get("/api/notificacoes").param("status", "FOO")
                        .header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        verifyNoInteractions(service);
    }

    @Test
    void nonNumericUnidadeIdIs400() throws Exception {
        mvc.perform(get("/api/notificacoes").param("unidadeId", "abc")
                        .header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void nonNumericIdInThePathIs400() throws Exception {
        mvc.perform(get("/api/notificacoes/abc").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void tiposInfracaoAsAdminReturnsIdAndNomeInSeedOrder() throws Exception {
        org.springframework.test.util.ReflectionTestUtils.setField(TIPO_A, "id", 1L);
        org.springframework.test.util.ReflectionTestUtils.setField(TIPO_B, "id", 2L);
        when(tipoRepository.findAllByOrderByIdAsc()).thenReturn(List.of(TIPO_A, TIPO_B));

        mvc.perform(get("/api/tipos-infracao").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].nome").value("Barulho excessivo"))
                .andExpect(jsonPath("$[1].nome").value("Animais em área comum"));
    }

    @Test
    void tiposInfracaoAsOwnerIs403() throws Exception {
        mvc.perform(get("/api/tipos-infracao").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        verifyNoInteractions(tipoRepository);
    }

    static final TipoInfracao TIPO_A = new TipoInfracao("Barulho excessivo");
    static final TipoInfracao TIPO_B = new TipoInfracao("Animais em área comum");
}
