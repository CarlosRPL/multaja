package br.ufpi.multaja.contestacao.service;

import br.ufpi.multaja.api.contestacao.ContestacaoDto;
import br.ufpi.multaja.contestacao.client.NotificacaoGateway;
import br.ufpi.multaja.contestacao.entity.Contestacao;
import br.ufpi.multaja.contestacao.repository.ContestacaoRepository;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.UserContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * This is the opposite of NotificacaoService.registrar: the remote call is deliberately INSIDE the transaction and
 * LAST. The dispute row is inserted and flushed first (the UNIQUE constraint turns a duplicate into a 409), then
 * notificacao-service is asked to move the notification to CONTESTADA. Any exception from that call leaves the method,
 * the transaction rolls back and nothing persists, so a refused or unreachable dependency never leaves a dispute
 * behind. Every exception involved is unchecked, which is what makes Spring roll back.
 * <p>
 * Lost-response recovery: if notificacao-service applies the change but the response (or the local commit) is lost,
 * the notification is CONTESTADA with no dispute row. notificacao-service filters by the snapshot owner before it
 * checks the status, so its 409 "already contested" for this caller proves the caller owns the notification; and this
 * transaction has just verified that no dispute row exists (concurrent duplicates block on the UNIQUE index and never
 * reach the remote call). That combination can only be an earlier attempt whose response was lost, so it is treated
 * as an already-applied transition and the local insert is kept, healing the orphan on the owner's retry. No saga.
 */
@Service
public class ContestacaoService {

    static final String MSG_JA_CONTESTADA = "Esta notificação já foi contestada.";

    private final ContestacaoRepository repository;
    private final NotificacaoGateway gateway;
    private final Clock clock;

    public ContestacaoService(ContestacaoRepository repository, NotificacaoGateway gateway, Clock clock) {
        this.repository = repository;
        this.gateway = gateway;
        this.clock = clock;
    }

    @Transactional
    public ContestacaoDto contestar(Long notificacaoId, String texto, Long proprietarioId) {
        repository.findByNotificacaoId(notificacaoId).ifPresent(existing -> {
            throw existing.getProprietarioId().equals(proprietarioId)
                    ? new ConflictException(MSG_JA_CONTESTADA)
                    : new NotFoundException("Notificação não encontrada."); // never reveal a foreign dispute
        });
        Contestacao contestacao = new Contestacao(notificacaoId, proprietarioId, texto.trim(),
                Instant.now(clock).truncatedTo(ChronoUnit.MILLIS));
        try {
            repository.saveAndFlush(contestacao);
        } catch (DataIntegrityViolationException e) {
            // UNIQUE(notificacao_id) lost a race. The transaction is rollback-only now: throw, never continue.
            throw new ConflictException(MSG_JA_CONTESTADA);
        }
        try {
            gateway.contestar(notificacaoId, proprietarioId); // LAST: any exception rolls the insert back
        } catch (ConflictException e) {
            if (!MSG_JA_CONTESTADA.equals(e.getMessage())) {
                throw e;
            }
            // Orphan: already CONTESTADA remotely by an earlier attempt whose response was lost. Keep our insert.
        }
        return toDto(contestacao);
    }

    /**
     * Admin answer. Locks the dispute row, applies the guarded transition (409/400 before anything is written),
     * flushes, and closes the notification LAST: any failure of that call propagates and rolls the answer back, so an
     * ACEITA/REJEITADA dispute never coexists with a CONTESTADA notification. /encerrar is idempotent, so a retry
     * after an outage succeeds.
     */
    @Transactional
    public ContestacaoDto responder(Long id, boolean aceitar, String justificativa) {
        Contestacao c = repository.buscarParaAtualizar(id)
                .orElseThrow(() -> new NotFoundException("Contestação não encontrada."));
        Instant agora = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        if (aceitar) {
            c.aceitar(justificativa, agora);
        } else {
            c.rejeitar(justificativa, agora);
        }
        repository.flush();
        gateway.encerrar(c.getNotificacaoId()); // LAST: any exception rolls the answer back
        return toDto(c);
    }

    /** Local read only (no inter-service call). Missing and foreign disputes are indistinguishable. */
    @Transactional(readOnly = true)
    public ContestacaoDto buscarPorNotificacao(Long notificacaoId, UserContext ctx) {
        return repository.findByNotificacaoId(notificacaoId)
                .filter(c -> ctx.isAdmin() || c.getProprietarioId().equals(ctx.userId()))
                .map(ContestacaoService::toDto)
                .orElseThrow(() -> new NotFoundException("Contestação não encontrada."));
    }

    static ContestacaoDto toDto(Contestacao c) {
        return new ContestacaoDto(c.getId(), c.getNotificacaoId(), c.getProprietarioId(), c.getTexto(),
                c.getDataEnvio(), c.getStatus(), c.getJustificativa(), c.getDataAnalise());
    }
}
