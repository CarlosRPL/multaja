package br.ufpi.multaja.api.contestacao;

/** Lifecycle of a dispute: it starts AGUARDANDO_ANALISE and the administrator moves it once to ACEITA or REJEITADA. */
public enum StatusContestacao {
    AGUARDANDO_ANALISE,
    ACEITA,
    REJEITADA
}
