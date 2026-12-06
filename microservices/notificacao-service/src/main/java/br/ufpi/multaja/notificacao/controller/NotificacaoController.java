package br.ufpi.multaja.notificacao.controller;

import br.ufpi.multaja.api.notificacao.NotificacaoDto;
import br.ufpi.multaja.api.usuario.Perfil;
import br.ufpi.multaja.notificacao.service.NotificacaoService;
import br.ufpi.multaja.util.RoleGuard;
import br.ufpi.multaja.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NotificacaoController {
    private final NotificacaoService service;

    public NotificacaoController(NotificacaoService service) {
        this.service = service;
    }

    /** Owner-only list. The owner id comes from the gateway-asserted header, never from a request parameter. */
    @GetMapping("/api/notificacoes/minhas")
    public List<NotificacaoDto> minhas(HttpServletRequest request) {
        UserContext ctx = UserContext.from(request);
        RoleGuard.require(ctx, Perfil.PROPRIETARIO);
        return service.listarMinhas(ctx.userId());
    }
}
