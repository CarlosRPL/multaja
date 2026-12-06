package br.ufpi.multaja.notificacao.repository;

import br.ufpi.multaja.notificacao.entity.Notificacao;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificacaoRepository extends JpaRepository<Notificacao, Long> {

    /** Owner isolation in SQL: only rows whose proprietario_id snapshot equals the caller. join fetch: open-in-view is off. */
    @Query("select n from Notificacao n join fetch n.tipoInfracao where n.proprietarioId = :p order by n.dataRegistro desc, n.id desc")
    List<Notificacao> minhas(@Param("p") Long proprietarioId);

    @Query("select n from Notificacao n join fetch n.tipoInfracao where n.id = :id")
    Optional<Notificacao> buscar(@Param("id") Long id);

    // RED stub: replaced by the real JPQL in GREEN
    default List<Notificacao> filtrar(Long unidadeId, br.ufpi.multaja.api.notificacao.StatusNotificacao status) {
        return List.of();
    }
}
