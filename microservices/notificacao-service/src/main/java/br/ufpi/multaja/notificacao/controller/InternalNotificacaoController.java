package br.ufpi.multaja.notificacao.controller;

import br.ufpi.multaja.api.notificacao.ContestarNotificacaoRequest;
import br.ufpi.multaja.notificacao.service.NotificacaoService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service status changes for contestacao-service (Feign). Deliberately a separate class from
 * NotificacaoController: it reads no identity headers and runs no role check. No gateway route matches /internal/**
 * and service ports are never published, so only containers on the Compose network reach it.
 */
@RestController
public class InternalNotificacaoController {

    private final NotificacaoService service;

    public InternalNotificacaoController(NotificacaoService service) {
        this.service = service;
    }

    @PostMapping("/internal/notificacoes/{id}/contestar")
    public ResponseEntity<Void> contestar(@PathVariable("id") Long id,
            @Valid @RequestBody ContestarNotificacaoRequest body) {
        service.contestar(id, body.proprietarioId());
        return ResponseEntity.noContent().build();
    }

    /** Idempotent: an already ENCERRADA notification answers 204 as well, so a retry after a lost response heals. */
    @PostMapping("/internal/notificacoes/{id}/encerrar")
    public ResponseEntity<Void> encerrar(@PathVariable("id") Long id) {
        service.encerrar(id);
        return ResponseEntity.noContent().build();
    }
}
