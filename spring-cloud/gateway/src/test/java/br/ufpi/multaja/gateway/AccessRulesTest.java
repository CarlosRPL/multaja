package br.ufpi.multaja.gateway;

import static br.ufpi.multaja.gateway.AccessRules.ADMIN;
import static br.ufpi.multaja.gateway.AccessRules.PROPRIETARIO;
import static br.ufpi.multaja.gateway.AccessRules.allowed;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** Pure matrix for the gateway role table (first match wins, default deny). No Spring context. */
class AccessRulesTest {

    @Test
    void minhasIsOwnerOnlyAndNotShadowedByTheIdRow() {
        assertThat(allowed(HttpMethod.GET, "/api/notificacoes/minhas", PROPRIETARIO)).isTrue();
        assertThat(allowed(HttpMethod.GET, "/api/notificacoes/minhas", ADMIN)).isFalse();
    }

    @Test
    void byIdIsAllowedForBothRoles() {
        assertThat(allowed(HttpMethod.GET, "/api/notificacoes/7", ADMIN)).isTrue();
        assertThat(allowed(HttpMethod.GET, "/api/notificacoes/7", PROPRIETARIO)).isTrue();
    }

    @Test
    void lifecycleMutationsAndStrayPathsAreDeniedForEveryRole() {
        for (String role : new String[] {ADMIN, PROPRIETARIO}) {
            assertThat(allowed(HttpMethod.PUT, "/api/notificacoes/7", role)).as("PUT " + role).isFalse();
            assertThat(allowed(HttpMethod.PATCH, "/api/notificacoes/7", role)).as("PATCH " + role).isFalse();
            assertThat(allowed(HttpMethod.DELETE, "/api/notificacoes/7", role)).as("DELETE " + role).isFalse();
            assertThat(allowed(HttpMethod.POST, "/api/notificacoes/7", role)).as("POST id " + role).isFalse();
            assertThat(allowed(HttpMethod.GET, "/api/notificacoes/7/extra", role)).as("extra " + role).isFalse();
            assertThat(allowed(HttpMethod.GET, "/api/notificacoes/", role)).as("trailing slash " + role).isFalse();
        }
    }

    @Test
    void adminListIsAdminOnly() {
        assertThat(allowed(HttpMethod.GET, "/api/notificacoes", ADMIN)).isTrue();
        assertThat(allowed(HttpMethod.GET, "/api/notificacoes", PROPRIETARIO)).isFalse();
    }

    @Test
    void registerIsAdminOnly() {
        assertThat(allowed(HttpMethod.POST, "/api/notificacoes", ADMIN)).isTrue();
        assertThat(allowed(HttpMethod.POST, "/api/notificacoes", PROPRIETARIO)).isFalse();
    }

    @Test
    void tiposInfracaoIsAdminOnly() {
        assertThat(allowed(HttpMethod.GET, "/api/tipos-infracao", ADMIN)).isTrue();
        assertThat(allowed(HttpMethod.GET, "/api/tipos-infracao", PROPRIETARIO)).isFalse();
    }

    @Test
    void putOnTheCollectionIsDeniedEvenForAdmin() {
        assertThat(allowed(HttpMethod.PUT, "/api/notificacoes", ADMIN)).isFalse();
        assertThat(allowed(HttpMethod.DELETE, "/api/notificacoes", ADMIN)).isFalse();
    }

    @Test
    void existingRowsKeepWorking() {
        assertThat(allowed(HttpMethod.GET, "/api/auth/me", ADMIN)).isTrue();
        assertThat(allowed(HttpMethod.GET, "/api/auth/me", PROPRIETARIO)).isTrue();
        assertThat(allowed(HttpMethod.GET, "/api/unidades", ADMIN)).isTrue();
        assertThat(allowed(HttpMethod.GET, "/api/unidades", PROPRIETARIO)).isFalse();
        assertThat(allowed(HttpMethod.GET, "/internal/unidades/1", ADMIN)).isFalse();
        assertThat(allowed(HttpMethod.GET, "/internal/unidades/1", PROPRIETARIO)).isFalse();
    }
}
