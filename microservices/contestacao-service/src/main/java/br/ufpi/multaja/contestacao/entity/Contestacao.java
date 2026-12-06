package br.ufpi.multaja.contestacao.entity;

import br.ufpi.multaja.api.contestacao.StatusContestacao;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "contestacao")
public class Contestacao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Id in notificacao-db: shared by convention, there is no cross-database foreign key. */
    @Column(name = "notificacao_id", nullable = false)
    private Long notificacaoId;

    /** Submitting owner; drives read isolation. */
    @Column(name = "proprietario_id", nullable = false)
    private Long proprietarioId;

    @Column(nullable = false, length = 2000)
    private String texto;

    @Column(name = "data_envio", nullable = false)
    private Instant dataEnvio;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatusContestacao status;

    @Column(length = 1000)
    private String justificativa;

    @Column(name = "data_analise")
    private Instant dataAnalise;

    protected Contestacao() {}

    public Contestacao(Long notificacaoId, Long proprietarioId, String texto, Instant dataEnvio) {
        this.notificacaoId = notificacaoId;
        this.proprietarioId = proprietarioId;
        this.texto = texto;
        this.dataEnvio = dataEnvio;
        this.status = StatusContestacao.AGUARDANDO_ANALISE;
    }

    /** Accepts the dispute. Justification is optional: trimmed, null when blank. */
    public void aceitar(String justificativa, Instant quando) {
        exigirAguardando();
        this.status = StatusContestacao.ACEITA;
        this.justificativa = (justificativa == null || justificativa.isBlank()) ? null : justificativa.trim();
        this.dataAnalise = quando;
    }

    /** Rejects the dispute. Check order matters: "already analyzed" (409) wins over "blank justification" (400). */
    public void rejeitar(String justificativa, Instant quando) {
        exigirAguardando();
        if (justificativa == null || justificativa.isBlank()) {
            throw new BadRequestException("Informe a justificativa da rejeição.");
        }
        this.status = StatusContestacao.REJEITADA;
        this.justificativa = justificativa.trim();
        this.dataAnalise = quando;
    }

    private void exigirAguardando() {
        if (status != StatusContestacao.AGUARDANDO_ANALISE) {
            throw new ConflictException("Esta contestação já foi analisada.");
        }
    }

    public Long getId() { return id; }
    public Long getNotificacaoId() { return notificacaoId; }
    public Long getProprietarioId() { return proprietarioId; }
    public String getTexto() { return texto; }
    public Instant getDataEnvio() { return dataEnvio; }
    public StatusContestacao getStatus() { return status; }
    public String getJustificativa() { return justificativa; }
    public Instant getDataAnalise() { return dataAnalise; }
}
