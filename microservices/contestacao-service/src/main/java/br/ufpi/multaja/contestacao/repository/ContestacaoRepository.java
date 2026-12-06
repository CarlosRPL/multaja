package br.ufpi.multaja.contestacao.repository;

import br.ufpi.multaja.contestacao.entity.Contestacao;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContestacaoRepository extends JpaRepository<Contestacao, Long> {

    Optional<Contestacao> findByNotificacaoId(Long notificacaoId);

    /** Row lock for the answer; only valid inside a transaction. Serializes two admins answering the same dispute. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Contestacao c where c.id = :id")
    Optional<Contestacao> buscarParaAtualizar(@Param("id") Long id);
}
