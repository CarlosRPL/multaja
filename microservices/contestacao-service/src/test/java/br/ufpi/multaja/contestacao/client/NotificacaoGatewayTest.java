package br.ufpi.multaja.contestacao.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import br.ufpi.multaja.api.notificacao.ContestarNotificacaoRequest;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import br.ufpi.multaja.util.UnprocessableEntityException;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * translate() matrix and breaker behavior against the real application.yml breaker settings, without database or
 * Eureka: only NotificacaoGateway, AOP and the Resilience4j auto-configuration are loaded; the Feign client is a mock.
 */
@SpringBootTest(classes = {NotificacaoGateway.class, NotificacaoGatewayTest.Cfg.class})
class NotificacaoGatewayTest {

    @TestConfiguration
    @ImportAutoConfiguration({AopAutoConfiguration.class,
            io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration.class})
    static class Cfg {}

    @Autowired NotificacaoGateway gateway;
    @Autowired CircuitBreakerRegistry registry;
    @MockitoBean NotificacaoClient client;

    static Request request() {
        return Request.create(Request.HttpMethod.POST, "/internal/notificacoes/7/contestar", Map.of(),
                (Request.Body) null, new RequestTemplate());
    }

    static byte[] json(String message) {
        return ("{\"status\":0,\"message\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8);
    }

    CircuitBreaker breaker() {
        return registry.circuitBreaker("notificacao");
    }

    void clientThrows(FeignException e) {
        doThrow(e).when(client).contestar(eq(7L), any(ContestarNotificacaoRequest.class));
    }

    @BeforeEach
    void resetBreaker() {
        breaker().reset(); // the registry is shared by every test in this context
    }

    @Test
    void okCallsTheClientOnceWithTheOwnerAndKeepsTheBreakerClosed() {
        gateway.contestar(7L, 2L);

        verify(client, times(1)).contestar(7L, new ContestarNotificacaoRequest(2L));
        assertThat(breaker().getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void notFoundBecomesNotFoundWithTheServersMessage() {
        clientThrows(new FeignException.NotFound("nf", request(), json("Notificação não encontrada."), null));

        assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Notificação não encontrada.");
    }

    @Test
    void conflictBecomesConflictCarryingTheServersMessage() {
        clientThrows(new FeignException.Conflict("c", request(), json("Esta notificação está encerrada."), null));

        assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Esta notificação está encerrada.");
    }

    @Test
    void unprocessableBecomesUnprocessableWithTheExactDeadlineMessage() {
        clientThrows(new FeignException.UnprocessableEntity("u", request(),
                json("O prazo para contestar terminou em 10/12/2026."), null));

        assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessage("O prazo para contestar terminou em 10/12/2026.");
    }

    @Test
    void unprocessableWithANonJsonBodyUsesTheDefaultMessage() {
        clientThrows(new FeignException.UnprocessableEntity("u", request(),
                "<html>proxy error</html>".getBytes(StandardCharsets.UTF_8), null));

        assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessage("Operação não permitida.");
    }

    @Test
    void badRequestIsABadRequestAndAnyOtherClientErrorIsAContractError() {
        clientThrows(new FeignException.BadRequest("b", request(), json("Requisição inválida."), null));
        assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Requisição inválida.");

        clientThrows(new FeignException.Forbidden("f", request(), null, null));
        assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                .isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("status 403");
    }

    @Test
    void businessClientErrorsNeverCountAsBreakerFailures() {
        FeignException[] rejections = {
                new FeignException.NotFound("nf", request(), json("Notificação não encontrada."), null),
                new FeignException.Conflict("c", request(), json("Esta notificação já foi contestada."), null),
                new FeignException.UnprocessableEntity("u", request(), json("O prazo para contestar terminou em 01/12/2026."), null)};

        for (int round = 0; round < 4; round++) {
            for (FeignException rejection : rejections) {
                clientThrows(rejection); // doThrow: when(...) would re-invoke the previous stub
                assertThatThrownBy(() -> gateway.contestar(7L, 2L)).isInstanceOf(RuntimeException.class);
            }
        }
        assertThat(breaker().getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(breaker().getMetrics().getNumberOfFailedCalls()).isZero();
        verify(client, times(12)).contestar(eq(7L), any(ContestarNotificacaoRequest.class));
    }

    @Test
    void fourServerErrorsOpenTheBreakerAndTheFifthCallDoesNotReachTheClient() {
        clientThrows(new FeignException.ServiceUnavailable("down", request(), null, null));

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasMessage(NotificacaoGateway.MSG_INDISPONIVEL);
        }
        assertThat(breaker().getState()).isEqualTo(CircuitBreaker.State.OPEN);

        assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(NotificacaoGateway.MSG_INDISPONIVEL);
        verify(client, times(4)).contestar(eq(7L), any(ContestarNotificacaoRequest.class));
    }

    @Test
    void aReadTimeoutBecomesServiceUnavailable() {
        clientThrows(new RetryableException(-1, "Read timed out", Request.HttpMethod.POST,
                new SocketTimeoutException("Read timed out"), (Long) null, request()));

        assertThatThrownBy(() -> gateway.contestar(7L, 2L))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(NotificacaoGateway.MSG_INDISPONIVEL);
    }

    @Test
    void translateFailsClosedForAnOpenBreakerAndForAnythingUnknown() {
        CallNotPermittedException open = CallNotPermittedException.createCallNotPermittedException(breaker());

        assertThat(NotificacaoGateway.translate(open))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(NotificacaoGateway.MSG_INDISPONIVEL);
        assertThat(NotificacaoGateway.translate(new RuntimeException("boom")))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(NotificacaoGateway.MSG_INDISPONIVEL);
    }

    @Test
    void breakerSettingsMatchTheDemoContract() {
        var config = breaker().getCircuitBreakerConfig();

        assertThat(config.getSlidingWindowSize()).isEqualTo(4);
        assertThat(config.getMinimumNumberOfCalls()).isEqualTo(4);
        assertThat(config.getFailureRateThreshold()).isEqualTo(50f);
        assertThat(config.getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(2);
    }

    // ---- encerrar (shares breaker "notificacao" with contestar) ----

    @Test
    void encerrarSuccessInvokesTheClientOnce() {
        gateway.encerrar(7L);

        verify(client, times(1)).encerrar(7L);
        assertThat(breaker().getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void encerrarConflictBecomesConflictCarryingTheServersMessage() {
        doThrow(new FeignException.Conflict("c", request(), json("A notificação ainda não foi contestada."), null))
                .when(client).encerrar(7L);

        assertThatThrownBy(() -> gateway.encerrar(7L))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A notificação ainda não foi contestada.");
    }

    @Test
    void encerrarServerErrorBecomesServiceUnavailable() {
        doThrow(new FeignException.ServiceUnavailable("down", request(), null, null)).when(client).encerrar(7L);

        assertThatThrownBy(() -> gateway.encerrar(7L))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(NotificacaoGateway.MSG_INDISPONIVEL);
    }
}
