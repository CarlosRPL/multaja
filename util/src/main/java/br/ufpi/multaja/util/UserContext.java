package br.ufpi.multaja.util;

import br.ufpi.multaja.api.usuario.Perfil;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Caller identity asserted by the gateway via X-User-Id / X-User-Role.
 * Services trust these headers only because their ports are never published and the
 * gateway strips every client-supplied copy before injecting its own.
 */
public record UserContext(Long userId, String role) {
    public static final String HEADER_ID = "X-User-Id";
    public static final String HEADER_ROLE = "X-User-Role";

    public static UserContext from(HttpServletRequest req) {
        String id = req.getHeader(HEADER_ID);
        String role = req.getHeader(HEADER_ROLE);
        if (id == null || id.isBlank() || role == null || role.isBlank()) {
            throw new InvalidCredentialsException();
        }
        try {
            return new UserContext(Long.valueOf(id.trim()), role.trim());
        } catch (NumberFormatException e) {
            throw new InvalidCredentialsException();
        }
    }

    public boolean isAdmin() {
        return Perfil.ADMIN.name().equals(role);
    }
}
