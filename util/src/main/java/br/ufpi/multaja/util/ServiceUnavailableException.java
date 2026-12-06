package br.ufpi.multaja.util;

/** A downstream dependency is unavailable (timeout, 5xx, open circuit breaker): 503, nothing was persisted. */
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}
