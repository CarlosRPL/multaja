package br.ufpi.multaja.notificacao.repository;

import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.notificacao.entity.Notificacao;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificacaoRepository extends JpaRepository<Notificacao, Long> {

    /** Owner isolation in SQL: only rows whose proprietario_id snapshot equals the caller. join fetch: open-in-view is off. */
    @Query("select n from Notificacao n join fetch n.tipoInfracao where n.proprietarioId = :p order by n.dataRegistro desc, n.id desc")
    List<Notificacao> minhas(@Param("p") Long proprietarioId);

    @Query("select n from Notificacao n join fetch n.tipoInfracao where n.id = :id")
    Optional<Notificacao> buscar(@Param("id") Long id);

    /** Admin browse: both filters optional and combinable (null = no restriction), newest first. */
    @Query("""
            select n from Notificacao n join fetch n.tipoInfracao
            where (:unidadeId is null or n.unidadeId = :unidadeId)
              and (:status is null or n.status = :status)
            order by n.dataRegistro desc, n.id desc""")
    List<Notificacao> filtrar(@Param("unidadeId") Long unidadeId, @Param("status") StatusNotificacao status);

    /**
     * Row lock for status transitions; only valid inside a transaction. No join fetch, so only the notification row
     * is locked (not tipo_infracao).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from Notificacao n where n.id = :id")
    Optional<Notificacao> buscarParaAtualizar(@Param("id") Long id);
}
