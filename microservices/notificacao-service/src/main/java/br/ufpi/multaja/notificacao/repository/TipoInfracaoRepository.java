package br.ufpi.multaja.notificacao.repository;

import br.ufpi.multaja.notificacao.entity.TipoInfracao;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TipoInfracaoRepository extends JpaRepository<TipoInfracao, Long> {

    List<TipoInfracao> findAllByOrderByIdAsc();
}
