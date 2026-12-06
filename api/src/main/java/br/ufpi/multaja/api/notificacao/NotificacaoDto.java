package br.ufpi.multaja.api.notificacao;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Notification contract shared with the frontend and Phase 3. unidadeCodigo / proprietarioId are snapshots taken at
 * registration time; contestacaoEmAberto is derived from the status (CONTESTADA). prazoLimite (last allowed day, in
 * America/Fortaleza), podeContestar and motivoBloqueio are computed by the server (notificacao-service) on every DTO
 * and the browser never recomputes them; podeContestar is true exactly when motivoBloqueio is null.
 */
public record NotificacaoDto(
        Long id,
        Long unidadeId,
        String unidadeCodigo,
        Long proprietarioId,
        Long tipoInfracaoId,
        String tipoInfracaoNome,
        String descricao,
        LocalDate dataOcorrencia,
        Instant dataRegistro,
        StatusNotificacao status,
        boolean contestacaoEmAberto,
        LocalDate prazoLimite,
        boolean podeContestar,
        MotivoBloqueio motivoBloqueio) {}
