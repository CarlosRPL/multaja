package br.ufpi.multaja.gateway;

import static br.ufpi.multaja.gateway.AccessRules.ADMIN;
import static br.ufpi.multaja.gateway.AccessRules.PROPRIETARIO;
import static br.ufpi.multaja.gateway.AccessRules.allowed;
import static br.ufpi.multaja.gateway.AccessRules.isPublic;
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

    @Test
    void submittingADisputeIsOwnerOnly() {
        assertThat(allowed(HttpMethod.POST, "/api/contestacoes", PROPRIETARIO)).isTrue();
        assertThat(allowed(HttpMethod.POST, "/api/contestacoes", ADMIN)).isFalse();
    }

    @Test
    void readingTheDisputeOfANotificationIsAllowedForBothRoles() {
        assertThat(allowed(HttpMethod.GET, "/api/contestacoes/notificacao/7", ADMIN)).isTrue();
        assertThat(allowed(HttpMethod.GET, "/api/contestacoes/notificacao/7", PROPRIETARIO)).isTrue();
    }

    @Test
    void strayDisputePathsAndInternalEndpointsAreDeniedForEveryRole() {
        for (String role : new String[] {ADMIN, PROPRIETARIO}) {
            assertThat(allowed(HttpMethod.GET, "/api/contestacoes", role)).as("list " + role).isFalse();
            assertThat(allowed(HttpMethod.POST, "/api/contestacoes/notificacao/7", role)).as("POST by notificacao " + role).isFalse();
            assertThat(allowed(HttpMethod.GET, "/api/contestacoes/5", role)).as("GET by id " + role).isFalse();
            assertThat(allowed(HttpMethod.GET, "/api/contestacoes/notificacao/", role)).as("empty id " + role).isFalse();
            assertThat(allowed(HttpMethod.POST, "/api/contestacoes/", role)).as("trailing slash " + role).isFalse();
            assertThat(allowed(HttpMethod.POST, "/internal/notificacoes/5/contestar", role)).as("internal " + role).isFalse();
        }
    }

    @Test
    void answeringADisputeIsAdminOnly() {
        for (String verb : new String[] {"aceitar", "rejeitar"}) {
            assertThat(allowed(HttpMethod.POST, "/api/contestacoes/5/" + verb, ADMIN)).as(verb + " ADMIN").isTrue();
            assertThat(allowed(HttpMethod.POST, "/api/contestacoes/5/" + verb, PROPRIETARIO)).as(verb + " PROPRIETARIO").isFalse();
        }
    }

    @Test
    void otherVerbsUnknownActionsAndTrailingSlashesOnTheAnswerPathsAreDeniedForEveryRole() {
        for (String role : new String[] {ADMIN, PROPRIETARIO}) {
            assertThat(allowed(HttpMethod.GET, "/api/contestacoes/5/aceitar", role)).as("GET aceitar " + role).isFalse();
            assertThat(allowed(HttpMethod.PUT, "/api/contestacoes/5/aceitar", role)).as("PUT aceitar " + role).isFalse();
            assertThat(allowed(HttpMethod.GET, "/api/contestacoes/5/rejeitar", role)).as("GET rejeitar " + role).isFalse();
            assertThat(allowed(HttpMethod.POST, "/api/contestacoes/5/anular", role)).as("anular " + role).isFalse();
            assertThat(allowed(HttpMethod.POST, "/api/contestacoes/5/aceitar/", role)).as("trailing slash " + role).isFalse();
            assertThat(allowed(HttpMethod.POST, "/api/contestacoes/5/rejeitar/", role)).as("trailing slash rejeitar " + role).isFalse();
        }
    }

    @Test
    void theThreeServiceDocsAreTheOnlyNewPublicRows() {
        for (String svc : new String[] {"usuario", "notificacao", "contestacao"}) {
            assertThat(isPublic(HttpMethod.GET, "/v3/api-docs/" + svc)).as("GET doc " + svc).isTrue();
        }
        assertThat(isPublic(HttpMethod.POST, "/api/auth/login")).isTrue();
        assertThat(isPublic(HttpMethod.POST, "/v3/api-docs/usuario")).isFalse();
        assertThat(isPublic(HttpMethod.GET, "/v3/api-docs")).isFalse();
        assertThat(isPublic(HttpMethod.GET, "/v3/api-docs/usuario/x")).isFalse();
        assertThat(isPublic(HttpMethod.GET, "/v3/api-docs/swagger-config")).isFalse();
        assertThat(isPublic(HttpMethod.GET, "/internal/unidades/1")).isFalse();
        assertThat(isPublic(HttpMethod.GET, "/actuator/circuitbreakers")).isFalse();
        assertThat(isPublic(HttpMethod.GET, "/api/notificacoes")).isFalse();
    }

    @Test
    void docPathsAreNotRoleRows() {
        for (String role : new String[] {ADMIN, PROPRIETARIO}) {
            assertThat(allowed(HttpMethod.GET, "/v3/api-docs/usuario", role)).as("doc " + role).isFalse();
        }
    }
}
