package br.ufpi.multaja.util;

/** Business conflict with the current state of a resource; mapped to HTTP 409. Unchecked: transactions roll back. */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
