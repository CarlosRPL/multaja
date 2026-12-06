package br.ufpi.multaja.api.notificacao;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Notification contract shared with the frontend and Phase 3. unidadeCodigo / proprietarioId are snapshots taken at
 * registration time; contestacaoEmAberto is derived from the status (CONTESTADA).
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
        boolean contestacaoEmAberto) {}
