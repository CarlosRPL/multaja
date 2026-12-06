package br.ufpi.multaja.notificacao.controller;

import br.ufpi.multaja.api.notificacao.NotificacaoDto;
import br.ufpi.multaja.api.notificacao.NovaNotificacaoRequest;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.api.usuario.Perfil;
import br.ufpi.multaja.notificacao.service.NotificacaoService;
import br.ufpi.multaja.util.RoleGuard;
import br.ufpi.multaja.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NotificacaoController {
    private final NotificacaoService service;

    public NotificacaoController(NotificacaoService service) {
        this.service = service;
    }

    /** ADMIN browse with optional unit/status filters; bad values are mapped to 400 by the global handler. */
    @GetMapping("/api/notificacoes")
    public List<NotificacaoDto> listar(
            @RequestParam(name = "unidadeId", required = false) Long unidadeId,
            @RequestParam(name = "status", required = false) StatusNotificacao status,
            HttpServletRequest request) {
        RoleGuard.require(UserContext.from(request), Perfil.ADMIN);
        return service.listar(unidadeId, status);
    }

    /** Owner-only list. The owner id comes from the gateway-asserted header, never from a request parameter. */
    @GetMapping("/api/notificacoes/minhas")
    public List<NotificacaoDto> minhas(HttpServletRequest request) {
        UserContext ctx = UserContext.from(request);
        RoleGuard.require(ctx, Perfil.PROPRIETARIO);
        return service.listarMinhas(ctx.userId());
    }

    /** Owner gets 404 (never 403) for another owner's id; ADMIN sees any. The literal /minhas wins over /{id}. */
    @GetMapping("/api/notificacoes/{id}")
    public NotificacaoDto buscar(@PathVariable("id") Long id, HttpServletRequest request) {
        UserContext ctx = UserContext.from(request);
        RoleGuard.require(ctx, Perfil.ADMIN, Perfil.PROPRIETARIO);
        return service.buscar(id, ctx);
    }

    /** ADMIN registers a notification; the owner is resolved from usuario-service, never taken from the body. */
    @PostMapping("/api/notificacoes")
    public ResponseEntity<NotificacaoDto> registrar(@Valid @RequestBody NovaNotificacaoRequest body,
            HttpServletRequest request) {
        RoleGuard.require(UserContext.from(request), Perfil.ADMIN);
        return ResponseEntity.status(HttpStatus.CREATED).body(service.registrar(body));
    }
}
