package br.ufpi.multaja.api.contestacao;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Admin rejection of a dispute. The justification is mandatory (non-blank, at most 1000 UTF-16 code units) because
 * the owner reads it as the reason for the decision.
 */
public record RejeitarContestacaoRequest(@NotBlank @Size(max = 1000) String justificativa) {}
