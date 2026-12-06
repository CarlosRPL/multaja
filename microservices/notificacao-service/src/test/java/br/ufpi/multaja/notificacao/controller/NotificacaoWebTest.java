package br.ufpi.multaja.notificacao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.ufpi.multaja.api.notificacao.NotificacaoDto;
import br.ufpi.multaja.api.notificacao.NovaNotificacaoRequest;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.notificacao.entity.TipoInfracao;
import br.ufpi.multaja.notificacao.repository.TipoInfracaoRepository;
import br.ufpi.multaja.notificacao.service.NotificacaoService;
import br.ufpi.multaja.util.GlobalControllerExceptionHandler;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.validation.ValidationConfigurationCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Pins the service-side identity contract for the owner endpoints: X-User-Id / X-User-Role -> 200 / 401 / 403 / 404. */
@WebMvcTest(controllers = {NotificacaoController.class, TipoInfracaoController.class})
@Import({GlobalControllerExceptionHandler.class, NotificacaoWebTest.FixedClockConfig.class})
class NotificacaoWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean NotificacaoService service;
    @MockitoBean TipoInfracaoRepository tipoRepository;

    static NotificacaoDto dto(Long id, Long proprietarioId) {
        return new NotificacaoDto(id, 1L, "Apto 101", proprietarioId, 1L, "Barulho excessivo",
                "Som alto após as 22h.", LocalDate.of(2026, 12, 3), Instant.parse("2026-12-04T15:00:00Z"),
                StatusNotificacao.PENDENTE, false, LocalDate.of(2026, 12, 9), true, null);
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
    void anUnmappedFailureReturnsTheHttpErrorInfoBodyWith500AndNoInternals() throws Exception {
        when(service.listarMinhas(2L)).thenThrow(new NullPointerException("boom: internal detail"));

        mvc.perform(get("/api/notificacoes/minhas").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("Erro interno."))
                .andExpect(jsonPath("$.path").value("/api/notificacoes/minhas"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("boom"))));
    }

    @Test
    void springWebExceptionsKeepTheirOwnStatusInsteadOfBecoming500() throws Exception {
        mvc.perform(post("/api/notificacoes/minhas").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.message").value("Requisição inválida."));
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
    void byIdAsOwnerCarriesTheComputedDeadlineFields() throws Exception {
        when(service.buscar(eq(1L), any())).thenReturn(dto(1L, 2L));

        mvc.perform(get("/api/notificacoes/1").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prazoLimite").value("2026-12-09"))
                .andExpect(jsonPath("$.podeContestar").value(true))
                .andExpect(jsonPath("$.motivoBloqueio").doesNotExist());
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

    /** 2026-12-07T02:30Z is 23:30 on 2026-12-06 in Fortaleza: the Clock-based date rule must follow the local day. */
    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-07T02:30:00Z"), ZoneId.of("America/Fortaleza"));
        }

        @Bean
        ValidationConfigurationCustomizer validationClockCustomizer(Clock clock) {
            return configuration -> configuration.clockProvider(() -> clock);
        }
    }

    static String json(String unidadeId, String descricao, String dataOcorrencia, String extra) {
        StringBuilder b = new StringBuilder("{");
        if (unidadeId != null) b.append("\"unidadeId\":").append(unidadeId).append(",");
        b.append("\"tipoInfracaoId\":1,");
        if (descricao != null) b.append("\"descricao\":\"").append(descricao).append("\",");
        if (dataOcorrencia != null) b.append("\"dataOcorrencia\":\"").append(dataOcorrencia).append("\",");
        b.append(extra);
        if (b.charAt(b.length() - 1) == ',') b.setLength(b.length() - 1);
        return b.append("}").toString();
    }

    static String valid() {
        return json("1", "Som alto após as 22h.", "2026-12-06", "");
    }

    org.springframework.test.web.servlet.ResultActions postAsAdmin(String body) throws Exception {
        return mvc.perform(post("/api/notificacoes").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-User-Id", "1").header("X-User-Role", "ADMIN"));
    }

    @Test
    void validAdminPostIs201WithTheServiceBody() throws Exception {
        when(service.registrar(any())).thenReturn(dto(6L, 2L));

        postAsAdmin(valid())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(6))
                .andExpect(jsonPath("$.status").value("PENDENTE"));
    }

    @Test
    void ownerPostWithAValidBodyIs403AndTheServiceIsNeverCalled() throws Exception {
        mvc.perform(post("/api/notificacoes").contentType(MediaType.APPLICATION_JSON).content(valid())
                        .header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        verify(service, never()).registrar(any());
    }

    @Test
    void blankDescricaoIs400() throws Exception {
        postAsAdmin(json("1", "   ", "2026-12-06", "")).andExpect(status().isBadRequest());
        verify(service, never()).registrar(any());
    }

    @Test
    void missingUnidadeIdIs400() throws Exception {
        postAsAdmin(json(null, "texto", "2026-12-06", "")).andExpect(status().isBadRequest());
    }

    @Test
    void missingDataOcorrenciaIs400() throws Exception {
        postAsAdmin(json("1", "texto", null, "")).andExpect(status().isBadRequest());
    }

    @Test
    void descricaoOf1001CharactersIs400() throws Exception {
        postAsAdmin(json("1", "x".repeat(1001), "2026-12-06", "")).andExpect(status().isBadRequest());
        verify(service, never()).registrar(any());
    }

    @Test
    void descricaoOfExactly1000CharactersIs201() throws Exception {
        when(service.registrar(any())).thenReturn(dto(6L, 2L));

        postAsAdmin(json("1", "x".repeat(1000), "2026-12-06", "")).andExpect(status().isCreated());
    }

    @Test
    void occurrenceDateEqualToTodayInFortalezaIsAccepted() throws Exception {
        when(service.registrar(any())).thenReturn(dto(6L, 2L));

        postAsAdmin(json("1", "texto", "2026-12-06", "")).andExpect(status().isCreated());
    }

    @Test
    void occurrenceDateOfTomorrowInFortalezaIsRejected() throws Exception {
        postAsAdmin(json("1", "texto", "2026-12-07", "")).andExpect(status().isBadRequest());
        verify(service, never()).registrar(any());
    }

    @Test
    void forgedStatusOwnerAndTimestampAreIgnored() throws Exception {
        when(service.registrar(any())).thenReturn(dto(6L, 2L));

        postAsAdmin(json("1", "texto", "2026-12-06",
                "\"status\":\"ENCERRADA\",\"proprietarioId\":3,\"dataRegistro\":\"2000-01-01T00:00:00Z\""))
                .andExpect(status().isCreated());

        ArgumentCaptor<NovaNotificacaoRequest> captured = ArgumentCaptor.forClass(NovaNotificacaoRequest.class);
        verify(service).registrar(captured.capture());
        assertThat(NovaNotificacaoRequest.class.getRecordComponents()).hasSize(4);
        assertThat(captured.getValue()).isEqualTo(
                new NovaNotificacaoRequest(1L, 1L, "texto", LocalDate.of(2026, 12, 6)));
    }

    @Test
    void dependencyOutageIs503WithTheUserFacingMessage() throws Exception {
        String msg = "Serviço de usuários indisponível, tente novamente.";
        when(service.registrar(any())).thenThrow(new ServiceUnavailableException(msg));

        postAsAdmin(valid())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value(msg));
    }

    @Test
    void unknownUnitIs400WithTheDomainMessage() throws Exception {
        when(service.registrar(any())).thenThrow(new BadRequestException("Unidade não encontrada."));

        postAsAdmin(valid())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unidade não encontrada."));
    }

    static final TipoInfracao TIPO_A = new TipoInfracao("Barulho excessivo");
    static final TipoInfracao TIPO_B = new TipoInfracao("Animais em área comum");
}
