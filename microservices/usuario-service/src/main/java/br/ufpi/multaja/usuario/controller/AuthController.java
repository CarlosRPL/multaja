package br.ufpi.multaja.usuario.controller;

import br.ufpi.multaja.api.usuario.LoginRequest;
import br.ufpi.multaja.api.usuario.LoginResponse;
import br.ufpi.multaja.usuario.service.AuthService;
import br.ufpi.multaja.api.usuario.UsuarioDto;
import br.ufpi.multaja.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        return service.login(req);
    }

    /** Identity comes only from the gateway-injected X-User-Id, never from the request body or query. */
    @GetMapping("/me")
    public UsuarioDto me(HttpServletRequest request) {
        return service.me(UserContext.from(request).userId());
    }
}
