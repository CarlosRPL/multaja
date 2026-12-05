package br.ufpi.multaja.usuario.service;

import br.ufpi.multaja.usuario.entity.Usuario;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Issues HS256 tokens (algorithm pinned; the gateway rejects anything else) and requires exp; the gateway verifies them with the same secret and claim names (sub, perfil). */
@Service
public class JwtService {
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String DEFAULT_DEMO_SECRET = "multaja-dev-secret-change-me-0123456789abcdef";

    private final SecretKey key;
    private final Duration ttl;

    public JwtService(@Value("${app.jwt.secret}") String secret, @Value("${app.jwt.ttl:8h}") Duration ttl) {
        if (DEFAULT_DEMO_SECRET.equals(secret)) {
            log.warn("Using the default demo JWT secret - set JWT_SECRET for any non-demo deployment");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)); // < 32 bytes => WeakKeyException
        this.ttl = ttl;
    }

    public String gerarToken(Usuario u) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(u.getId()))
                .claim("perfil", u.getPerfil().name())
                .claim("nome", u.getNome())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key, Jwts.SIG.HS256)   // explicit: the default would be HS384/HS512 for a 48/64+ byte secret
                .compact();
    }
}
