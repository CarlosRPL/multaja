package br.ufpi.multaja.notificacao.client;

import br.ufpi.multaja.api.usuario.UnidadeDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** Eureka-resolved client for usuario-service. Only UsuarioGateway may call it (the breaker lives there). */
@FeignClient(name = "usuario-service")
public interface UsuarioClient {

    @GetMapping("/internal/unidades/{id}")
    UnidadeDto buscar(@PathVariable("id") Long id);
}
