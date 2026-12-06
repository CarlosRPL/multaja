package br.ufpi.multaja.contestacao.client;

import br.ufpi.multaja.api.notificacao.ContestarNotificacaoRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** Eureka-resolved client for notificacao-service. Only NotificacaoGateway may call it (the breaker lives there). */
@FeignClient(name = "notificacao-service")
public interface NotificacaoClient {

    /** Answers 204 on success; the void return handles it and any other 2xx. */
    @PostMapping("/internal/notificacoes/{id}/contestar")
    void contestar(@PathVariable("id") Long id, @RequestBody ContestarNotificacaoRequest body);

    /** Idempotent on the remote side: 204 again when the notification is already ENCERRADA. */
    @PostMapping("/internal/notificacoes/{id}/encerrar")
    void encerrar(@PathVariable("id") Long id);
}
