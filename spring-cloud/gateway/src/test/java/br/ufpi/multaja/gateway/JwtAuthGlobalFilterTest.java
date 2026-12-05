package br.ufpi.multaja.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false", "app.jwt.secret=test-secret-for-jwt-0123456789abcdef-0123456789a"})
class JwtAuthGlobalFilterTest {

    static final HttpServer ECHO = startEcho();
    static final String SECRET = "test-secret-for-jwt-0123456789abcdef-0123456789a";

    /** Downstream stand-in: echoes the request headers it received as "name=value" lines. */
    static HttpServer startEcho() {
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            s.createContext("/", ex -> {
                String body = ex.getRequestHeaders().entrySet().stream()
                        .map(e -> e.getKey().toLowerCase() + "=" + String.join(",", e.getValue()))
                        .sorted().collect(Collectors.joining("\n"));
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200, b.length);
                ex.getResponseBody().write(b);
                ex.close();
            });
            s.start();
            return s;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry r) {
        // an indexed list in a higher-precedence property source REPLACES the whole yml list: declare a full route
        String p = "spring.cloud.gateway.server.webflux.routes[0].";
        r.add(p + "id", () -> "echo");
        r.add(p + "uri", () -> "http://127.0.0.1:" + ECHO.getAddress().getPort());
        r.add(p + "predicates[0]", () -> "Path=/api/**");
    }

    @AfterAll static void stop() { ECHO.stop(0); }

    @Autowired WebTestClient client;
    WebTestClient c;

    @BeforeEach void setUp() { c = client.mutate().responseTimeout(Duration.ofSeconds(30)).build(); }

    static String token(String sub, String perfil, long ttlMs) {
        return Jwts.builder().subject(sub).claim("perfil", perfil).claim("nome", "João")
                .expiration(new Date(System.currentTimeMillis() + ttlMs))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    /** Flip a character in the middle of the signature (the last char only carries padding bits). */
    static String tamper(String jwt) {
        int i = jwt.lastIndexOf('.') + 10;
        char c = jwt.charAt(i);
        return jwt.substring(0, i) + (c == 'A' ? 'B' : 'A') + jwt.substring(i + 1);
    }

    @Test void noToken_is401_withJsonBody() {
        c.get().uri("/api/auth/me").exchange().expectStatus().isUnauthorized()
                .expectHeader().contentTypeCompatibleWith("application/json")
                .expectBody().jsonPath("$.status").isEqualTo(401);
    }

    @Test void tamperedAndExpiredAndGarbage_are401() {
        String good = token("2", "PROPRIETARIO", 60_000);
        c.get().uri("/api/auth/me").header("Authorization", "Bearer " + tamper(good)).exchange().expectStatus().isUnauthorized();
        c.get().uri("/api/auth/me").header("Authorization", "Bearer " + token("2", "PROPRIETARIO", -60_000)).exchange().expectStatus().isUnauthorized();
        c.get().uri("/api/auth/me").header("Authorization", "Bearer not.a.jwt").exchange().expectStatus().isUnauthorized();
        c.get().uri("/api/auth/me").header("Authorization", "Basic abc").exchange().expectStatus().isUnauthorized();
    }

    @Test void ownerOnAdminRoute_is403_adminOk() {
        c.get().uri("/api/unidades").header("Authorization", "Bearer " + token("2", "PROPRIETARIO", 60_000))
                .exchange().expectStatus().isForbidden();
        c.get().uri("/api/unidades").header("Authorization", "Bearer " + token("1", "ADMIN", 60_000))
                .exchange().expectStatus().isOk();
    }

    @Test void forgedHeaders_areStrippedAndReplacedFromJwt() {
        String body = c.get().uri("/api/auth/me")
                .header("Authorization", "Bearer " + token("2", "PROPRIETARIO", 60_000))
                .header("X-User-Id", "1").header("x-user-role", "ADMIN").header("X-User-Foo", "bar")
                .exchange().expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertThat(body).contains("x-user-id=2").contains("x-user-role=PROPRIETARIO")
                .doesNotContain("x-user-id=1").doesNotContain("ADMIN").doesNotContain("x-user-foo");
    }

    @Test void publicLogin_noToken_ok_andForgedHeadersStrippedToo() {
        String body = c.post().uri("/api/auth/login").header("X-User-Role", "ADMIN").header("X-User-Id", "1")
                .bodyValue("{}").exchange().expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertThat(body).doesNotContain("x-user-role").doesNotContain("x-user-id");
    }

    @Test void forgedHeadersWithoutToken_are401() {
        c.get().uri("/api/unidades").header("X-User-Role", "ADMIN").header("X-User-Id", "1")
                .exchange().expectStatus().isUnauthorized();
    }

    @Test void actuatorHealth_isPublic() {
        c.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }

    @Test void unmatchedProtectedPath_isDeniedByDefault() {
        c.get().uri("/api/notificacoes").header("Authorization", "Bearer " + token("1", "ADMIN", 60_000))
                .exchange().expectStatus().isForbidden();
    }
}
