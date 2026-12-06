package br.ufpi.multaja.api.contestacao;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Owner dispute request. Exactly two fields: the disputing owner is never part of the body, it comes from the
 * gateway-asserted identity, and status and dates are server-owned (unknown JSON properties are ignored).
 * The length limit counts UTF-16 code units, the same unit as the SPA's textarea maxLength and counter.
 */
public record NovaContestacaoRequest(
        @NotNull Long notificacaoId,
        @NotBlank @Size(max = 2000) String texto) {}
