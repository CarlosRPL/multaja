package br.ufpi.multaja.util;

/** Well-formed request that a business rule rejects (for example an expired deadline); mapped to HTTP 422. Unchecked. */
public class UnprocessableEntityException extends RuntimeException {
    public UnprocessableEntityException(String message) {
        super(message);
    }
}
