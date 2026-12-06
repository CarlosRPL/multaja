package br.ufpi.multaja.api.notificacao;

/** Why a notification cannot be disputed (null on the DTO means it can). Computed by notificacao-service only. */
public enum MotivoBloqueio {
    PRAZO_ENCERRADO,
    JA_CONTESTADA,
    ENCERRADA
}
