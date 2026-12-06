package br.ufpi.multaja.api.contestacao;

import jakarta.validation.constraints.Size;

/**
 * Admin acceptance of a dispute. The whole body is optional: the endpoint accepts no body, {} or a justification.
 * A blank justification is stored as null. The length limit counts UTF-16 code units, like the SPA counter.
 */
public record AceitarContestacaoRequest(@Size(max = 1000) String justificativa) {}
