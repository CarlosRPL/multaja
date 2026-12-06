package br.ufpi.multaja.notificacao.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.ufpi.multaja.api.usuario.UnidadeDto;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.SocketTimeoutException;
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
 * Breaker + typed fallback matrix against the real application.yml breaker settings, without database or Eureka:
 * only UsuarioGateway, AOP and the Resilience4j auto-configuration are loaded; the Feign client is a mock.
 */
@SpringBootTest(classes = {UsuarioGateway.class, UsuarioGatewayTest.Cfg.class})
class UsuarioGatewayTest {

    @TestConfiguration
    @ImportAutoConfiguration({AopAutoConfiguration.class,
            io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration.class})
    static class Cfg {}

    @Autowired UsuarioGateway gateway;
    @Autowired CircuitBreakerRegistry registry;
    @MockitoBean UsuarioClient client;

    static Request request() {
        return Request.create(Request.HttpMethod.GET, "/internal/unidades/1", Map.of(), (Request.Body) null,
                new RequestTemplate());
    }

    @BeforeEach
    void resetBreaker() {
        registry.circuitBreaker("usuario").reset();   // the registry is shared by every test in this context
    }

    @Test
    void okReturnsTheUnitAndKeepsTheBreakerClosed() {
        when(client.buscar(1L)).thenReturn(new UnidadeDto(1L, "Apto 101", 2L));

        assertThat(gateway.buscarUnidade(1L)).isEqualTo(new UnidadeDto(1L, "Apto 101", 2L));
        assertThat(registry.circuitBreaker("usuario").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void notFoundBecomesBadRequestAndNeverTripsTheBreaker() {
        when(client.buscar(9999L)).thenThrow(new FeignException.NotFound("nf", request(), null, null));

        for (int i = 0; i < 11; i++) {
            assertThatThrownBy(() -> gateway.buscarUnidade(9999L))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessage("Unidade não encontrada.");
        }
        assertThat(registry.circuitBreaker("usuario").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(registry.circuitBreaker("usuario").getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void badRequestBecomesBadRequestAndNeverTripsTheBreaker() {
        when(client.buscar(1L)).thenThrow(new FeignException.BadRequest("bad", request(), null, null));

        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(() -> gateway.buscarUnidade(1L))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessage("Unidade inválida.");
        }
        assertThat(registry.circuitBreaker("usuario").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(registry.circuitBreaker("usuario").getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void otherClientErrorsAreNotAnOutageAndNeverTripTheBreaker() {
        FeignException[] rejections = {
                new FeignException.Unauthorized("401", request(), null, null),
                new FeignException.Forbidden("403", request(), null, null),
                new FeignException.Conflict("409", request(), null, null),
                new FeignException.UnprocessableEntity("422", request(), null, null)};

        for (int round = 0; round < 3; round++) {
            for (FeignException rejection : rejections) {
                doThrow(rejection).when(client).buscar(1L);   // when(...) would re-invoke the previous stub
                assertThatThrownBy(() -> gateway.buscarUnidade(1L))
                        .isInstanceOf(IllegalStateException.class)
                        .isNotInstanceOf(ServiceUnavailableException.class)
                        .hasMessageContaining("status " + rejection.status());
            }
        }
        assertThat(registry.circuitBreaker("usuario").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(registry.circuitBreaker("usuario").getMetrics().getNumberOfFailedCalls()).isZero();
        verify(client, times(12)).buscar(1L);
    }

    @Test
    void anEmptyBodyFromUsuarioIsServiceUnavailableNotANullOwner() {
        when(client.buscar(1L)).thenReturn(null);

        assertThatThrownBy(() -> gateway.buscarUnidade(1L))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(UsuarioGateway.MSG_INDISPONIVEL);
    }

    @Test
    void fourServerErrorsOpenTheBreakerAndTheFifthCallDoesNotReachTheClient() {
        when(client.buscar(1L)).thenThrow(new FeignException.ServiceUnavailable("down", request(), null, null));

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> gateway.buscarUnidade(1L))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasMessage(UsuarioGateway.MSG_INDISPONIVEL);
        }
        assertThat(registry.circuitBreaker("usuario").getState()).isEqualTo(CircuitBreaker.State.OPEN);

        assertThatThrownBy(() -> gateway.buscarUnidade(1L))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(UsuarioGateway.MSG_INDISPONIVEL);
        verify(client, times(4)).buscar(1L);
    }

    @Test
    void aReadTimeoutBecomesServiceUnavailable() {
        when(client.buscar(1L)).thenThrow(new RetryableException(-1, "Read timed out", Request.HttpMethod.GET,
                new SocketTimeoutException("Read timed out"), (Long) null, request()));

        assertThatThrownBy(() -> gateway.buscarUnidade(1L))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(UsuarioGateway.MSG_INDISPONIVEL);
    }

    @Test
    void breakerSettingsMatchTheDemoContract() {
        var config = registry.circuitBreaker("usuario").getCircuitBreakerConfig();

        assertThat(config.getSlidingWindowSize()).isEqualTo(4);
        assertThat(config.getMinimumNumberOfCalls()).isEqualTo(4);
        assertThat(config.getFailureRateThreshold()).isEqualTo(50f);
        assertThat(config.getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(2);
    }
}
