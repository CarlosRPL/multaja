package br.ufpi.multaja.usuario.controller;

import br.ufpi.multaja.api.usuario.Perfil;
import br.ufpi.multaja.api.usuario.UnidadeDto;
import br.ufpi.multaja.usuario.entity.Unidade;
import br.ufpi.multaja.usuario.repository.UnidadeRepository;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.RoleGuard;
import br.ufpi.multaja.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UnidadeController {
    private final UnidadeRepository repository;

    public UnidadeController(UnidadeRepository repository) {
        this.repository = repository;
    }

    /** ADMIN-only probe: the gateway already answers 403, the service re-checks (defense in depth). */
    @GetMapping("/api/unidades")
    public List<UnidadeDto> listar(HttpServletRequest request) {
        RoleGuard.require(UserContext.from(request), Perfil.ADMIN);
        return repository.findAllByOrderByCodigoAsc().stream().map(UnidadeController::toDto).toList();
    }

    /**
     * Service-to-service lookup for Phase 2 (Feign). No role check on purpose: no gateway route matches
     * /internal/** and service ports are never published, so only containers on the Compose network reach it.
     */
    @GetMapping("/internal/unidades/{id}")
    public UnidadeDto buscar(@PathVariable Long id) {
        return repository.findById(id).map(UnidadeController::toDto)
                .orElseThrow(() -> new NotFoundException("Unidade não encontrada."));
    }

    private static UnidadeDto toDto(Unidade u) {
        return new UnidadeDto(u.getId(), u.getCodigo(), u.getProprietarioId());
    }
}
