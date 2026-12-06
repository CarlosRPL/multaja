package br.ufpi.multaja.util;

/** Domain-level 400 (for example an unknown unit or infraction type) with a user-facing pt-BR message. */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
