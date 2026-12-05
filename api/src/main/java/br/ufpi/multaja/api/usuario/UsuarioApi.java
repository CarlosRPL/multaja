package br.ufpi.multaja.api.usuario;

import java.util.List;

/** usuario-service contract. Plain Java (no MVC annotations) so :api stays servlet-free; Phase 2's Feign client mirrors it. */
public interface UsuarioApi {
    LoginResponse login(LoginRequest request);

    UsuarioDto me(Long userId);

    List<UnidadeDto> listarUnidades();

    UnidadeDto buscarUnidade(Long id);
}
