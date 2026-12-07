package br.ufpi.multaja.gateway;

import java.util.List;
import java.util.Set;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Ordered method+path -> allowed roles table. First match wins. No match = deny (403).
 * Default-deny also covers everything outside /api/ (notably /internal/**, which services expose without any
 * identity check): it is neither public nor in PROTECTED, so no role may reach it through the gateway. Never add a
 * PUBLIC/PROTECTED row (or a gateway route) for /internal/**.
 * Phases 2-3: append rows to PROTECTED (more specific rows first); a routed path with no row is denied for every role.
 */
public final class AccessRules {

    public static final String ADMIN = "ADMIN";
    public static final String PROPRIETARIO = "PROPRIETARIO";

    public record Rule(HttpMethod method, PathPattern pattern, Set<String> roles) {
        boolean matches(HttpMethod m, PathContainer path) {
            return (method == null || method.equals(m)) && pattern.matches(path);
        }
    }

    private static final PathPatternParser P = PathPatternParser.defaultInstance;

    private static Rule rule(HttpMethod m, String pattern, String... roles) {
        return new Rule(m, P.parse(pattern), Set.of(roles));
    }

    /**
     * Public (no token needed): the login plus the three exact doc GETs proxied to the services. The springdoc UI
     * paths need no row (served before routing). Never add a wildcard doc row.
     */
    private static final List<Rule> PUBLIC = List.of(
            rule(HttpMethod.POST, "/api/auth/login"),
            rule(HttpMethod.GET, "/v3/api-docs/usuario"),
            rule(HttpMethod.GET, "/v3/api-docs/notificacao"),
            rule(HttpMethod.GET, "/v3/api-docs/contestacao"));

    /** Phase-1 table; Phases 2-3 append rows here (more specific rows first). */
    private static final List<Rule> PROTECTED = List.of(
            rule(HttpMethod.GET, "/api/auth/me", ADMIN, PROPRIETARIO),
            rule(null, "/api/unidades/**", ADMIN),
            // literal /minhas BEFORE /{id}: otherwise {id} would swallow "minhas"
            rule(HttpMethod.GET, "/api/notificacoes/minhas", PROPRIETARIO),
            rule(HttpMethod.GET, "/api/notificacoes/{id}", ADMIN, PROPRIETARIO),
            rule(HttpMethod.POST, "/api/notificacoes", ADMIN),
            rule(HttpMethod.GET, "/api/notificacoes", ADMIN),
            rule(HttpMethod.GET, "/api/tipos-infracao", ADMIN),
            rule(HttpMethod.POST, "/api/contestacoes", PROPRIETARIO),
            rule(HttpMethod.GET, "/api/contestacoes/notificacao/{id}", ADMIN, PROPRIETARIO),
            rule(HttpMethod.POST, "/api/contestacoes/{id}/aceitar", ADMIN),
            rule(HttpMethod.POST, "/api/contestacoes/{id}/rejeitar", ADMIN)
    );

    public static boolean isPublic(HttpMethod m, String rawPath) {
        PathContainer path = PathContainer.parsePath(rawPath);
        return PUBLIC.stream().anyMatch(r -> r.matches(m, path));
    }

    /** @return true if role may call m+path */
    public static boolean allowed(HttpMethod m, String rawPath, String role) {
        PathContainer path = PathContainer.parsePath(rawPath);
        return PROTECTED.stream().filter(r -> r.matches(m, path)).findFirst()
                .map(r -> r.roles().contains(role)).orElse(false);
    }

    private AccessRules() {}
}
