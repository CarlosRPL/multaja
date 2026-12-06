package br.ufpi.multaja.api.notificacao;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Admin registration request. Exactly four fields: status, owner, unit code and registration time are server-owned,
 * so unknown JSON properties sent by a client are ignored and can never reach the entity.
 */
public record NovaNotificacaoRequest(
        @NotNull Long unidadeId,
        @NotNull Long tipoInfracaoId,
        @NotBlank @Size(max = 1000) String descricao,
        @NotNull @PastOrPresent LocalDate dataOcorrencia) {}
