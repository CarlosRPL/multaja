package br.ufpi.multaja.contestacao.client;

import br.ufpi.multaja.api.notificacao.ContestarNotificacaoRequest;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import br.ufpi.multaja.util.UnprocessableEntityException;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.stereotype.Service;

/**
 * Circuit-breaker wrapper around the notificacao-service calls. Fails closed: every fallback throws and none returns
 * normally, so a dispute is never persisted or acknowledged unless notificacao-service accepted the status change.
 * <p>
 * There is one fallback per operation and it always delegates to the pure {@link #translate(Throwable)}: Resilience4j
 * runs the fallback for ignored (business 4xx) exceptions too, so translate turns the server's 404/409/422/400 into
 * the matching domain exception with the server's own message; 5xx, timeouts, connection errors, a missing instance
 * and an open breaker become a 503; any other 4xx is a contract error surfaced as a 500.
 */
@Service
public class NotificacaoGateway {

    static final String MSG_INDISPONIVEL = "Serviço de notificações indisponível, tente novamente.";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final NotificacaoClient client;

    public NotificacaoGateway(NotificacaoClient client) {
        this.client = client;
    }

    @CircuitBreaker(name = "notificacao", fallbackMethod = "fallbackContestar")
    public void contestar(Long notificacaoId, Long proprietarioId) {
        client.contestar(notificacaoId, new ContestarNotificacaoRequest(proprietarioId));
    }

    /** Same parameters as the guarded method plus the exception last; the Exception type catches everything. */
    void fallbackContestar(Long notificacaoId, Long proprietarioId, Exception e) {
        throw translate(e);
    }

    /** Closes the notification after an answer. Shares breaker "notificacao" with contestar. */
    @CircuitBreaker(name = "notificacao", fallbackMethod = "fallbackEncerrar")
    public void encerrar(Long notificacaoId) {
        client.encerrar(notificacaoId);
    }

    void fallbackEncerrar(Long notificacaoId, Exception e) {
        throw translate(e);
    }

    /** Pure mapping, unit-tested row by row without Spring. */
    static RuntimeException translate(Throwable e) {
        if (e instanceof CallNotPermittedException) {
            return new ServiceUnavailableException(MSG_INDISPONIVEL);
        }
        if (e instanceof FeignException fe) {
            int status = fe.status(); // RetryableException (timeout, connection refused) has status -1
            if (status == 404) return new NotFoundException(message(fe, "Notificação não encontrada."));
            if (status == 409) return new ConflictException(message(fe, "Conflito de estado."));
            if (status == 422) return new UnprocessableEntityException(message(fe, "Operação não permitida."));
            if (status == 400) return new BadRequestException(message(fe, "Requisição inválida."));
            if (status >= 400 && status < 500) {
                return new IllegalStateException("notificacao-service rejected the call with status " + status, e);
            }
            return new ServiceUnavailableException(MSG_INDISPONIVEL);
        }
        return new ServiceUnavailableException(MSG_INDISPONIVEL);
    }

    private static String message(FeignException fe, String fallback) {
        try {
            String m = JSON.readTree(fe.contentUTF8()).path("message").asText("");
            return m.isBlank() ? fallback : m;
        } catch (Exception ex) {
            return fallback; // non-JSON body (HTML from a proxy, empty)
        }
    }
}
