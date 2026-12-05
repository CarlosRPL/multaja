package br.ufpi.multaja.usuario.repository;

import br.ufpi.multaja.usuario.entity.Unidade;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UnidadeRepository extends JpaRepository<Unidade, Long> {
    List<Unidade> findAllByOrderByCodigoAsc();
}
