package br.ufpi.multaja.api.notificacao;

import jakarta.validation.constraints.NotNull;

/**
 * Body of the internal /internal/notificacoes/{id}/contestar call. Sent only by contestacao-service, with the owner id
 * it took from the gateway-asserted identity; notificacao-service checks it against the notification's snapshot owner.
 */
public record ContestarNotificacaoRequest(@NotNull Long proprietarioId) {}
