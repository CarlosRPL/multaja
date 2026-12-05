package br.ufpi.multaja.usuario.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "unidade")
public class Unidade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String codigo;

    @Column(name = "proprietario_id", nullable = false)
    private Long proprietarioId;

    protected Unidade() {}

    public Unidade(Long id, String codigo, Long proprietarioId) {
        this.id = id;
        this.codigo = codigo;
        this.proprietarioId = proprietarioId;
    }

    public Long getId() { return id; }
    public String getCodigo() { return codigo; }
    public Long getProprietarioId() { return proprietarioId; }
}
