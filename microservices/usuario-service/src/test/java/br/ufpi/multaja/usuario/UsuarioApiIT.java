package br.ufpi.multaja.usuario;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Key auth endpoints on real PostgreSQL 17 with the real Flyway V1+V2 migrations and ddl-auto=validate (QUAL-02).
 * Identity comes from the gateway-asserted X-User-Id / X-User-Role headers: the service has no Spring Security.
 * Skipped (never failed) where no Docker daemon is reachable.
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class UsuarioApiIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired MockMvc mvc;

    private static String login(String email, String senha) {
        return "{\"email\":\"" + email + "\",\"senha\":\"" + senha + "\"}";
    }

    @Test
    void adminLoginReturnsTokenAndAdminProfile() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(login("admin@multaja.com", "admin123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value(not(emptyString())))
                .andExpect(jsonPath("$.usuario.perfil").value("ADMIN"))
                .andExpect(jsonPath("$.usuario.email").value("admin@multaja.com"));
    }

    @Test
    void ownerLoginReturnsProprietarioProfile() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(login("joao@multaja.com", "123456")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.perfil").value("PROPRIETARIO"))
                .andExpect(jsonPath("$.usuario.id").value(2));
    }

    @Test
    void wrongPasswordIs401() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(login("joao@multaja.com", "errada")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(not(emptyString())));
    }

    @Test
    void meResolvesTheSeededOwnerFromTheIdentityHeaders() throws Exception {
        mvc.perform(get("/api/auth/me").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("joao@multaja.com"))
                .andExpect(jsonPath("$.perfil").value("PROPRIETARIO"));
    }

    @Test
    void unitsAreAdminOnly() throws Exception {
        mvc.perform(get("/api/unidades").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.codigo == 'Apto 101' && @.proprietarioId == 2)]", hasSize(1)));
        mvc.perform(get("/api/unidades").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isForbidden());
    }

    @Test
    void openApiDocumentHidesInternalPathsAndDeclaresBearer() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/auth/login']").exists())
                .andExpect(jsonPath("$.paths['/internal/unidades/{id}']").doesNotExist());
    }
}
