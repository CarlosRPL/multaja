package br.ufpi.multaja.notificacao.entity;

import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.util.ConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "notificacao")
public class Notificacao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "unidade_id", nullable = false)
    private Long unidadeId;

    @Column(name = "unidade_codigo", nullable = false, length = 20)
    private String unidadeCodigo;

    @Column(name = "proprietario_id", nullable = false)
    private Long proprietarioId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tipo_infracao_id", nullable = false)
    private TipoInfracao tipoInfracao;

    @Column(nullable = false, length = 1000)
    private String descricao;

    @Column(name = "data_ocorrencia", nullable = false)
    private LocalDate dataOcorrencia;

    @Column(name = "data_registro", nullable = false)
    private Instant dataRegistro;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatusNotificacao status;

    protected Notificacao() {}

    public Notificacao(Long unidadeId, String unidadeCodigo, Long proprietarioId, TipoInfracao tipoInfracao,
                       String descricao, LocalDate dataOcorrencia, Instant dataRegistro, StatusNotificacao status) {
        this.unidadeId = unidadeId;
        this.unidadeCodigo = unidadeCodigo;
        this.proprietarioId = proprietarioId;
        this.tipoInfracao = tipoInfracao;
        this.descricao = descricao;
        this.dataOcorrencia = dataOcorrencia;
        this.dataRegistro = dataRegistro;
        this.status = status;
    }

    public Long getId() { return id; }
    public Long getUnidadeId() { return unidadeId; }
    public String getUnidadeCodigo() { return unidadeCodigo; }
    public Long getProprietarioId() { return proprietarioId; }
    public TipoInfracao getTipoInfracao() { return tipoInfracao; }
    public String getDescricao() { return descricao; }
    public LocalDate getDataOcorrencia() { return dataOcorrencia; }
    public Instant getDataRegistro() { return dataRegistro; }
    public StatusNotificacao getStatus() { return status; }

    /** The only legal entry into CONTESTADA: PENDENTE -> CONTESTADA. */
    public void marcarContestada() {
        if (status != StatusNotificacao.PENDENTE) {
            throw new ConflictException("Esta notificação não está pendente.");
        }
        this.status = StatusNotificacao.CONTESTADA;
    }

    /** The only legal entry into ENCERRADA: CONTESTADA -> ENCERRADA. */
    public void marcarEncerrada() {
        if (status != StatusNotificacao.CONTESTADA) {
            throw new ConflictException("A notificação não possui contestação em aberto.");
        }
        this.status = StatusNotificacao.ENCERRADA;
    }
}
