package br.ufpi.multaja.usuario.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.ufpi.multaja.api.usuario.Perfil;
import br.ufpi.multaja.api.usuario.UsuarioDto;
import br.ufpi.multaja.usuario.entity.Unidade;
import br.ufpi.multaja.usuario.repository.UnidadeRepository;
import br.ufpi.multaja.usuario.service.AuthService;
import br.ufpi.multaja.util.GlobalControllerExceptionHandler;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Pins the service-side identity contract: X-User-Id / X-User-Role -> 401 / 403 / 404 / 200. */
@WebMvcTest(controllers = {AuthController.class, UnidadeController.class})
@Import(GlobalControllerExceptionHandler.class)
class UsuarioWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean AuthService authService;
    @MockitoBean UnidadeRepository unidadeRepository;

    @Test
    void meWithoutIdentityHeadersIs401() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void meWithNonNumericIdIs401NotA500() throws Exception {
        mvc.perform(get("/api/auth/me").header("X-User-Id", "abc").header("X-User-Role", "ADMIN"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void meResolvesCallerFromHeaders() throws Exception {
        when(authService.me(2L)).thenReturn(new UsuarioDto(2L, "João Silva", "joao@multaja.com", Perfil.PROPRIETARIO));

        mvc.perform(get("/api/auth/me").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.perfil").value("PROPRIETARIO"));
        verify(authService).me(2L);
    }

    @Test
    void unidadesAsProprietarioIs403() throws Exception {
        mvc.perform(get("/api/unidades").header("X-User-Id", "2").header("X-User-Role", "PROPRIETARIO"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void unidadesAsAdminListsOrdered() throws Exception {
        when(unidadeRepository.findAllByOrderByCodigoAsc())
                .thenReturn(List.of(new Unidade(1L, "Apto 101", 2L), new Unidade(2L, "Apto 102", 2L)));

        mvc.perform(get("/api/unidades").header("X-User-Id", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].codigo").value("Apto 101"))
                .andExpect(jsonPath("$[1].proprietarioId").value(2));
    }

    @Test
    void internalUnknownUnitIs404() throws Exception {
        when(unidadeRepository.findById(99L)).thenReturn(Optional.empty());

        mvc.perform(get("/internal/unidades/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void internalKnownUnitReturnsDto() throws Exception {
        when(unidadeRepository.findById(1L)).thenReturn(Optional.of(new Unidade(1L, "Apto 101", 2L)));

        mvc.perform(get("/internal/unidades/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.codigo").value("Apto 101"))
                .andExpect(jsonPath("$.proprietarioId").value(2));
    }
}
