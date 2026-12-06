package br.ufpi.multaja.notificacao.controller;

import br.ufpi.multaja.api.notificacao.TipoInfracaoDto;
import br.ufpi.multaja.api.usuario.Perfil;
import br.ufpi.multaja.notificacao.repository.TipoInfracaoRepository;
import br.ufpi.multaja.util.RoleGuard;
import br.ufpi.multaja.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TipoInfracaoController {
    private final TipoInfracaoRepository tipoRepository;

    public TipoInfracaoController(TipoInfracaoRepository tipoRepository) {
        this.tipoRepository = tipoRepository;
    }

    /** Read-only list for the admin registration form, in seed (id) order. */
    @GetMapping("/api/tipos-infracao")
    public List<TipoInfracaoDto> listar(HttpServletRequest request) {
        RoleGuard.require(UserContext.from(request), Perfil.ADMIN);
        return tipoRepository.findAllByOrderByIdAsc().stream()
                .map(t -> new TipoInfracaoDto(t.getId(), t.getNome())).toList();
    }
}
