package br.ufpi.multaja.notificacao.client;

import br.ufpi.multaja.api.usuario.UnidadeDto;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.stereotype.Service;

/**
 * Circuit-breaker wrapper around the usuario-service call. Fails closed: every fallback throws, none returns a fake
 * UnidadeDto, so a notification is never stored without a resolved owner. Resilience4j picks the most specific
 * fallback type: 404 and 400 (ignored by the breaker) become a 400; any other 4xx (401/403/409/422...) is a
 * contract/config error, not an outage, so it is surfaced as an internal error (500) instead of "retry later";
 * open breaker, 5xx, timeouts and connection errors become a 503.
 */
@Service
public class UsuarioGateway {

    static final String MSG_INDISPONIVEL = "Serviço de usuários indisponível, tente novamente.";

    private final UsuarioClient client;

    public UsuarioGateway(UsuarioClient client) {
        this.client = client;
    }

    @CircuitBreaker(name = "usuario", fallbackMethod = "fallback")
    public UnidadeDto buscarUnidade(Long id) {
        UnidadeDto unidade = client.buscar(id);
        if (unidade == null) {
            // 2xx with an empty body: the dependency is broken. Count it as a failure and never let a null owner through.
            throw new ServiceUnavailableException(MSG_INDISPONIVEL);
        }
        return unidade;
    }

    UnidadeDto fallback(Long id, FeignException.NotFound e) {
        throw new BadRequestException("Unidade não encontrada.");
    }

    UnidadeDto fallback(Long id, FeignException.BadRequest e) {
        throw new BadRequestException("Unidade inválida.");
    }

    /** Any other 4xx (401, 403, 409, 422...): the dependency answered, retrying later will not help. */
    UnidadeDto fallback(Long id, FeignException.FeignClientException e) {
        throw new IllegalStateException("usuario-service rejected the unit lookup with status " + e.status(), e);
    }

    UnidadeDto fallback(Long id, CallNotPermittedException e) {
        throw new ServiceUnavailableException(MSG_INDISPONIVEL);
    }

    UnidadeDto fallback(Long id, FeignException e) {
        throw new ServiceUnavailableException(MSG_INDISPONIVEL);
    }
}
