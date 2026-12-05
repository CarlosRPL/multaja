package br.ufpi.multaja.usuario.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.ufpi.multaja.api.usuario.LoginRequest;
import br.ufpi.multaja.api.usuario.LoginResponse;
import br.ufpi.multaja.api.usuario.Perfil;
import br.ufpi.multaja.usuario.entity.Usuario;
import br.ufpi.multaja.usuario.repository.UsuarioRepository;
import br.ufpi.multaja.util.InvalidCredentialsException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    private static final String SECRET = "unit-test-secret-0123456789-abcdefghijklmnopqrstuv"; // 48+ chars
    private static final Pattern HASH = Pattern.compile("\\$2a\\$10\\$[./A-Za-z0-9]{53}");

    private UsuarioRepository repository;
    private PasswordEncoder encoder;
    private AuthService service;

    @BeforeEach
    void setUp() throws IOException {
        repository = mock(UsuarioRepository.class);
        encoder = spy(new BCryptPasswordEncoder());
        service = new AuthService(repository, encoder, new JwtService(SECRET, Duration.ofHours(8)));

        Usuario admin = new Usuario(1L, "Administrador", "admin@multaja.com", seedHash("admin@multaja.com"), Perfil.ADMIN);
        when(repository.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(repository.findByEmailIgnoreCase("admin@multaja.com")).thenReturn(Optional.of(admin));
        when(repository.findByEmailIgnoreCase("ADMIN@MULTAJA.COM")).thenReturn(Optional.of(admin));
    }

    @Test
    void adminLoginReturnsTokenWithSubPerfilAndNome() {
        LoginResponse response = service.login(new LoginRequest("admin@multaja.com", "admin123"));

        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(response.token()).getPayload();
        assertThat(claims.getSubject()).isEqualTo("1");
        assertThat(claims.get("perfil", String.class)).isEqualTo("ADMIN");
        assertThat(claims.get("nome", String.class)).isEqualTo("Administrador");
        assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime()).isEqualTo(Duration.ofHours(8).toMillis());
        assertThat(response.usuario().id()).isEqualTo(1L);
        assertThat(response.usuario().perfil()).isEqualTo(Perfil.ADMIN);
    }

    @Test
    void emailLookupIgnoresCase() {
        LoginResponse response = service.login(new LoginRequest("ADMIN@MULTAJA.COM", "admin123"));

        assertThat(response.usuario().email()).isEqualTo("admin@multaja.com");
    }

    @Test
    void wrongPasswordIsRejected() {
        assertThatThrownBy(() -> service.login(new LoginRequest("admin@multaja.com", "errada")))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void unknownEmailIsRejectedWithSameMessageAndStillRunsBcrypt() {
        InvalidCredentialsException wrongPassword = catchInvalid(new LoginRequest("admin@multaja.com", "errada"));
        org.mockito.Mockito.clearInvocations(encoder);

        InvalidCredentialsException unknownEmail = catchInvalid(new LoginRequest("ninguem@multaja.com", "errada"));

        assertThat(unknownEmail.getMessage()).isEqualTo(wrongPassword.getMessage());
        verify(encoder, times(1)).matches(anyString(), anyString());
    }

    @Test
    void seedHashesMatchDocumentedPasswords() throws IOException {
        BCryptPasswordEncoder real = new BCryptPasswordEncoder();

        assertThat(real.matches("admin123", seedHash("admin@multaja.com"))).isTrue();
        for (String email : List.of("joao@multaja.com", "maria@multaja.com", "carlos@multaja.com")) {
            assertThat(real.matches("123456", seedHash(email))).as(email).isTrue();
        }
    }

    private InvalidCredentialsException catchInvalid(LoginRequest request) {
        try {
            service.login(request);
        } catch (InvalidCredentialsException e) {
            return e;
        }
        throw new AssertionError("expected InvalidCredentialsException");
    }

    /** Reads the BCrypt hash on the V2__seed.sql line that mentions the given e-mail. */
    private static String seedHash(String email) throws IOException {
        try (InputStream in = AuthServiceTest.class.getResourceAsStream("/db/migration/V2__seed.sql")) {
            assertThat(in).as("V2__seed.sql on the test classpath").isNotNull();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (line.contains("'" + email + "'")) {
                    Matcher m = HASH.matcher(line);
                    assertThat(m.find()).as("hash on seed line for " + email).isTrue();
                    return m.group();
                }
            }
        }
        throw new AssertionError("no seed line for " + email);
    }
}
