package br.ufpi.multaja.contestacao.controller;

import br.ufpi.multaja.api.contestacao.ContestacaoDto;
import br.ufpi.multaja.api.contestacao.NovaContestacaoRequest;
import br.ufpi.multaja.api.usuario.Perfil;
import br.ufpi.multaja.contestacao.service.ContestacaoService;
import br.ufpi.multaja.util.RoleGuard;
import br.ufpi.multaja.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ContestacaoController {
    private final ContestacaoService service;

    public ContestacaoController(ContestacaoService service) {
        this.service = service;
    }

    /** PROPRIETARIO disputes a notification. The owner id comes only from the gateway-asserted identity, never the body. */
    @PostMapping("/api/contestacoes")
    public ResponseEntity<ContestacaoDto> contestar(@Valid @RequestBody NovaContestacaoRequest body,
            HttpServletRequest request) {
        UserContext ctx = UserContext.from(request);
        RoleGuard.require(ctx, Perfil.PROPRIETARIO);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.contestar(body.notificacaoId(), body.texto(), ctx.userId()));
    }
}
