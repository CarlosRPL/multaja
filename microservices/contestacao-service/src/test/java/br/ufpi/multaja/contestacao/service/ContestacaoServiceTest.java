package br.ufpi.multaja.contestacao.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.ufpi.multaja.api.contestacao.ContestacaoDto;
import br.ufpi.multaja.api.contestacao.StatusContestacao;
import br.ufpi.multaja.contestacao.client.NotificacaoGateway;
import br.ufpi.multaja.contestacao.entity.Contestacao;
import br.ufpi.multaja.contestacao.repository.ContestacaoRepository;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import br.ufpi.multaja.util.UnprocessableEntityException;
import br.ufpi.multaja.util.UserContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;

/** The one-dispute rule, the local-first/remote-last order and owner isolation, without Spring or a database. */
class ContestacaoServiceTest {

    static final String JA_CONTESTADA = "Esta notificação já foi contestada.";
    static final Instant AGORA = Instant.parse("2026-12-06T17:30:00.123456Z"); // micros prove the truncation to millis

    final ContestacaoRepository repository = mock(ContestacaoRepository.class);
    final NotificacaoGateway gateway = mock(NotificacaoGateway.class);
    final Clock clock = Clock.fixed(AGORA, ZoneId.of("America/Fortaleza"));
    final ContestacaoService service = new ContestacaoService(repository, gateway, clock);

    static Contestacao disputeOf(Long proprietarioId) {
        return new Contestacao(7L, proprietarioId, "Texto", Instant.parse("2026-12-05T10:00:00Z"));
    }

    @Test
    void contestarSavesAndFlushesThenCallsTheRemoteLast() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Contestacao.class))).thenAnswer(inv -> inv.getArgument(0));

        ContestacaoDto dto = service.contestar(7L, "  Não fui eu.  ", 2L);

        InOrder order = inOrder(repository, gateway);
        order.verify(repository).saveAndFlush(any(Contestacao.class));
        order.verify(gateway).contestar(7L, 2L);
        assertThat(dto.status()).isEqualTo(StatusContestacao.AGUARDANDO_ANALISE);
        assertThat(dto.texto()).isEqualTo("Não fui eu.");
        assertThat(dto.notificacaoId()).isEqualTo(7L);
        assertThat(dto.proprietarioId()).isEqualTo(2L);
        assertThat(dto.dataEnvio()).isEqualTo(AGORA.truncatedTo(ChronoUnit.MILLIS));
        assertThat(dto.justificativa()).isNull();
        assertThat(dto.dataAnalise()).isNull();
    }

    @Test
    void anExistingDisputeOfTheSameOwnerIsAConflictWithNoWriteAndNoRemoteCall() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.of(disputeOf(2L)));

        assertThatThrownBy(() -> service.contestar(7L, "Texto", 2L))
                .isInstanceOf(ConflictException.class)
                .hasMessage(JA_CONTESTADA);
        verify(repository, org.mockito.Mockito.never()).saveAndFlush(any());
        verifyNoInteractions(gateway);
    }

    @Test
    void anExistingDisputeOfAnotherOwnerLooksLikeAMissingNotification() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.of(disputeOf(3L)));

        assertThatThrownBy(() -> service.contestar(7L, "Texto", 2L))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Notificação não encontrada.");
        verify(repository, org.mockito.Mockito.never()).saveAndFlush(any());
        verifyNoInteractions(gateway);
    }

    @Test
    void losingTheUniqueRaceIsAConflictAndTheRemoteIsNeverCalled() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Contestacao.class)))
                .thenThrow(new DataIntegrityViolationException("uk_contestacao_notificacao"));

        assertThatThrownBy(() -> service.contestar(7L, "Texto", 2L))
                .isInstanceOf(ConflictException.class)
                .hasMessage(JA_CONTESTADA);
        verifyNoInteractions(gateway);
    }

    @Test
    void aBusinessRefusalFromTheRemotePropagatesSoTheTransactionRollsBack() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Contestacao.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new UnprocessableEntityException("O prazo para contestar terminou em 01/12/2026."))
                .when(gateway).contestar(7L, 2L);

        assertThatThrownBy(() -> service.contestar(7L, "Texto", 2L))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessage("O prazo para contestar terminou em 01/12/2026.");
    }

    @Test
    void aRemoteAlreadyContestedWithNoLocalDisputeIsALostResponseAndTheInsertIsKept() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Contestacao.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new ConflictException(JA_CONTESTADA)).when(gateway).contestar(7L, 2L);

        ContestacaoDto dto = service.contestar(7L, "Texto", 2L);

        verify(repository).saveAndFlush(any(Contestacao.class));
        assertThat(dto.status()).isEqualTo(StatusContestacao.AGUARDANDO_ANALISE);
        assertThat(dto.notificacaoId()).isEqualTo(7L);
        assertThat(dto.proprietarioId()).isEqualTo(2L);
    }

    @Test
    void anotherRemoteConflictStillRollsBackTheInsert() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Contestacao.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new ConflictException("Esta notificação está encerrada.")).when(gateway).contestar(7L, 2L);

        assertThatThrownBy(() -> service.contestar(7L, "Texto", 2L))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Esta notificação está encerrada.");
    }

    @Test
    void anOutageOfTheRemotePropagatesAndIsNeverSwallowed() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Contestacao.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new ServiceUnavailableException("Serviço de notificações indisponível, tente novamente."))
                .when(gateway).contestar(7L, 2L);

        assertThatThrownBy(() -> service.contestar(7L, "Texto", 2L))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void theOwnerReadsTheirOwnDispute() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.of(disputeOf(2L)));

        ContestacaoDto dto = service.buscarPorNotificacao(7L, new UserContext(2L, "PROPRIETARIO"));

        assertThat(dto.notificacaoId()).isEqualTo(7L);
        assertThat(dto.proprietarioId()).isEqualTo(2L);
        verifyNoInteractions(gateway);
    }

    @Test
    void aForeignDisputeAndAMissingDisputeAreIndistinguishable() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.of(disputeOf(2L)));
        when(repository.findByNotificacaoId(8L)).thenReturn(Optional.empty());
        UserContext maria = new UserContext(3L, "PROPRIETARIO");

        assertThatThrownBy(() -> service.buscarPorNotificacao(7L, maria))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Contestação não encontrada.");
        assertThatThrownBy(() -> service.buscarPorNotificacao(8L, maria))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Contestação não encontrada.");
    }

    @Test
    void anAdminReadsAnyDispute() {
        when(repository.findByNotificacaoId(7L)).thenReturn(Optional.of(disputeOf(2L)));

        ContestacaoDto dto = service.buscarPorNotificacao(7L, new UserContext(1L, "ADMIN"));

        assertThat(dto.proprietarioId()).isEqualTo(2L);
    }

    // ---- responder (admin answer) ----

    @Test
    void responderLocksReadsMutatesFlushesThenClosesTheNotificationLast() {
        Contestacao c = disputeOf(2L);
        when(repository.buscarParaAtualizar(5L)).thenReturn(Optional.of(c));

        ContestacaoDto dto = service.responder(5L, true, null);

        InOrder order = inOrder(repository, gateway);
        order.verify(repository).buscarParaAtualizar(5L);
        order.verify(repository).flush();
        order.verify(gateway).encerrar(7L);
        assertThat(dto.status()).isEqualTo(StatusContestacao.ACEITA);
        assertThat(dto.dataAnalise()).isEqualTo(AGORA.truncatedTo(ChronoUnit.MILLIS));
        assertThat(dto.justificativa()).isNull();
    }

    @Test
    void responderRejectingStoresTheTrimmedJustification() {
        when(repository.buscarParaAtualizar(5L)).thenReturn(Optional.of(disputeOf(2L)));

        ContestacaoDto dto = service.responder(5L, false, "  Câmeras confirmam.  ");

        assertThat(dto.status()).isEqualTo(StatusContestacao.REJEITADA);
        assertThat(dto.justificativa()).isEqualTo("Câmeras confirmam.");
        verify(gateway).encerrar(7L);
    }

    @Test
    void responderOnAnUnknownDisputeIs404AndNeverCallsTheGateway() {
        when(repository.buscarParaAtualizar(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.responder(5L, true, null))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Contestação não encontrada.");
        verifyNoInteractions(gateway);
    }

    @Test
    void responderOnAnAlreadyAnalyzedDisputeIsAConflictAndNeverCallsTheGateway() {
        Contestacao c = disputeOf(2L);
        c.aceitar(null, AGORA);
        when(repository.buscarParaAtualizar(5L)).thenReturn(Optional.of(c));

        assertThatThrownBy(() -> service.responder(5L, false, "Motivo"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Esta contestação já foi analisada.");
        verifyNoInteractions(gateway);
    }

    @Test
    void responderRejectingWithABlankJustificationIs400AndNeverCallsTheGateway() {
        when(repository.buscarParaAtualizar(5L)).thenReturn(Optional.of(disputeOf(2L)));

        assertThatThrownBy(() -> service.responder(5L, false, "   "))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Informe a justificativa da rejeição.");
        verifyNoInteractions(gateway);
        verify(repository, org.mockito.Mockito.never()).flush();
    }

    @Test
    void anOutageWhileClosingPropagatesOutOfResponderSoTheTransactionRollsBack() {
        when(repository.buscarParaAtualizar(5L)).thenReturn(Optional.of(disputeOf(2L)));
        doThrow(new ServiceUnavailableException("Serviço de notificações indisponível, tente novamente."))
                .when(gateway).encerrar(7L);

        assertThatThrownBy(() -> service.responder(5L, true, null))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
