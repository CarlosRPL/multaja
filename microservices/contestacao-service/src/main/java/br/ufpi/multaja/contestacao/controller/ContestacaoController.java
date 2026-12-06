package br.ufpi.multaja.contestacao.controller;

import br.ufpi.multaja.api.contestacao.AceitarContestacaoRequest;
import br.ufpi.multaja.api.contestacao.ContestacaoDto;
import br.ufpi.multaja.api.contestacao.NovaContestacaoRequest;
import br.ufpi.multaja.api.contestacao.RejeitarContestacaoRequest;
import br.ufpi.multaja.api.usuario.Perfil;
import br.ufpi.multaja.contestacao.service.ContestacaoService;
import br.ufpi.multaja.util.RoleGuard;
import br.ufpi.multaja.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    /** ADMIN accepts a dispute. The body is optional: none, {} or {justificativa}. */
    @PostMapping("/api/contestacoes/{id}/aceitar")
    public ContestacaoDto aceitar(@PathVariable("id") Long id,
            @Valid @RequestBody(required = false) AceitarContestacaoRequest body, HttpServletRequest request) {
        RoleGuard.require(UserContext.from(request), Perfil.ADMIN);
        return service.responder(id, true, body == null ? null : body.justificativa());
    }

    /** ADMIN rejects a dispute. The justification is mandatory: blank, missing or over 1000 characters is 400. */
    @PostMapping("/api/contestacoes/{id}/rejeitar")
    public ContestacaoDto rejeitar(@PathVariable("id") Long id, @Valid @RequestBody RejeitarContestacaoRequest body,
            HttpServletRequest request) {
        RoleGuard.require(UserContext.from(request), Perfil.ADMIN);
        return service.responder(id, false, body.justificativa());
    }

    /**
     * The dispute of a notification. The owner who submitted it and any ADMIN get 200; a missing dispute and another
     * owner's dispute both give the same 404. A non-numeric id is a type mismatch, mapped to 400 by the global handler.
     */
    @GetMapping("/api/contestacoes/notificacao/{notificacaoId}")
    public ContestacaoDto buscarPorNotificacao(@PathVariable("notificacaoId") Long notificacaoId,
            HttpServletRequest request) {
        UserContext ctx = UserContext.from(request);
        RoleGuard.require(ctx, Perfil.ADMIN, Perfil.PROPRIETARIO);
        return service.buscarPorNotificacao(notificacaoId, ctx);
    }
}
