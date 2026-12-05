package br.ufpi.multaja.util;

import br.ufpi.multaja.api.usuario.Perfil;
import java.util.Arrays;

/** Service-side role check (defense in depth behind the gateway's path rules). */
public final class RoleGuard {
    private RoleGuard() {}

    public static void require(UserContext ctx, Perfil... allowed) {
        boolean ok = Arrays.stream(allowed).anyMatch(p -> p.name().equals(ctx.role()));
        if (!ok) {
            throw new ForbiddenException("Acesso negado para o seu perfil.");
        }
    }
}
