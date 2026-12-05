package br.ufpi.multaja.gateway;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class JwtAuthGlobalFilter implements GlobalFilter, Ordered {

    static final String HDR_ID = "X-User-Id";
    static final String HDR_ROLE = "X-User-Role";
    private static final String INTERNAL_PREFIX = "x-user-";

    private static final Logger log = LoggerFactory.getLogger(JwtAuthGlobalFilter.class);
    private static final String DEFAULT_DEMO_SECRET = "multaja-dev-secret-change-me-0123456789abcdef";

    private final SecretKey key;

    public JwtAuthGlobalFilter(@Value("${app.jwt.secret}") String secret) {
        if (DEFAULT_DEMO_SECRET.equals(secret)) {
            log.warn("Using the default demo JWT secret - set JWT_SECRET for any non-demo deployment");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)); // >= 32 bytes or fail fast
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var request = exchange.getRequest();

        // 1) ALWAYS strip any client-supplied identity headers (public and protected routes alike)
        ServerWebExchange clean = exchange.mutate().request(r -> r.headers(h ->
                h.keySet().removeIf(k -> k.toLowerCase().startsWith(INTERNAL_PREFIX)))).build();

        // 2) reject non-canonical paths BEFORE any rule check: the role table and the Path predicate match the literal
        //    string, while the downstream service (Tomcat) may normalize it to a different target (public or protected)
        if (isNonCanonical(request.getPath().value())) {
            return error(exchange, HttpStatus.BAD_REQUEST, "Caminho inválido.");
        }

        // 3) public routes pass through (still stripped)
        if (AccessRules.isPublic(request.getMethod(), request.getPath().value())) {
            return chain.filter(clean);
        }

        // 4) token check
        String auth = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (auth == null || !auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return error(exchange, HttpStatus.UNAUTHORIZED, "Token de autenticação ausente.");
        }
        Claims claims;
        try {
            Jws<Claims> jws = Jwts.parser().verifyWith(key).build().parseSignedClaims(auth.substring(7).trim());
            // pin the algorithm (jjwt would also accept HS384/HS512 for a longer key) and require an expiry
            if (!"HS256".equals(jws.getHeader().getAlgorithm()) || jws.getPayload().getExpiration() == null) {
                return error(exchange, HttpStatus.UNAUTHORIZED, "Token inválido ou expirado.");
            }
            claims = jws.getPayload();
        } catch (JwtException | IllegalArgumentException e) {   // expired, tampered, malformed
            return error(exchange, HttpStatus.UNAUTHORIZED, "Token inválido ou expirado.");
        }
        String userId = claims.getSubject();
        String perfil = claims.get("perfil", String.class);
        if (userId == null || perfil == null) {
            return error(exchange, HttpStatus.UNAUTHORIZED, "Token inválido ou expirado.");
        }

        // 5) role table
        if (!AccessRules.allowed(request.getMethod(), request.getPath().value(), perfil)) {
            return error(exchange, HttpStatus.FORBIDDEN, "Acesso negado para o seu perfil.");
        }

        // 6) inject identity from the validated token and forward the MUTATED exchange
        ServerWebExchange authed = clean.mutate().request(r -> r.headers(h -> {
            h.set(HDR_ID, userId);
            h.set(HDR_ROLE, perfil);
        })).build();
        return chain.filter(authed);
    }

    /** True if the raw (still percent-encoded) path has dot segments, empty segments, path params or encoded separators. */
    static boolean isNonCanonical(String rawPath) {
        String p = rawPath.toLowerCase(Locale.ROOT);
        return p.contains("..") || p.contains("/./") || p.endsWith("/.") || p.contains("//")
                || p.contains(";") || p.contains("\\")
                || p.contains("%2e") || p.contains("%2f") || p.contains("%5c");
    }

    private static Mono<Void> error(ServerWebExchange ex, HttpStatus status, String msg) {
        var res = ex.getResponse();
        res.setStatusCode(status);
        res.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"timestamp\":\"" + Instant.now() + "\",\"status\":" + status.value()
                + ",\"error\":\"" + status.getReasonPhrase() + "\",\"message\":\"" + msg
                + "\",\"path\":\"" + ex.getRequest().getPath().value().replaceAll("[\"\\\\\\p{Cntrl}]", "") + "\"}";
        DataBuffer buf = res.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return res.writeWith(Mono.just(buf));
    }

    @Override
    public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }
}
