package br.ufpi.multaja.contestacao.repository;

import br.ufpi.multaja.contestacao.entity.Contestacao;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContestacaoRepository extends JpaRepository<Contestacao, Long> {

    Optional<Contestacao> findByNotificacaoId(Long notificacaoId);
}
