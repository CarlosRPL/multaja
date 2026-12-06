package br.ufpi.multaja.api.contestacao;

import java.time.Instant;

/** A dispute as read by the owner who submitted it or by an administrator. justificativa and dataAnalise are null until analyzed. */
public record ContestacaoDto(
        Long id,
        Long notificacaoId,
        Long proprietarioId,
        String texto,
        Instant dataEnvio,
        StatusContestacao status,
        String justificativa,
        Instant dataAnalise) {}
