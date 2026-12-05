package br.ufpi.multaja.usuario.service;

import br.ufpi.multaja.api.usuario.LoginRequest;
import br.ufpi.multaja.api.usuario.LoginResponse;
import br.ufpi.multaja.api.usuario.UsuarioDto;
import br.ufpi.multaja.usuario.entity.Usuario;
import br.ufpi.multaja.usuario.repository.UsuarioRepository;
import br.ufpi.multaja.util.InvalidCredentialsException;
import br.ufpi.multaja.util.NotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    /** Valid BCrypt cost-10 hash: unknown e-mails still pay the BCrypt cost (no user-enumeration timing). */
    static final String DUMMY_HASH = "$2a$10$ZtN4dP9oFiUsT06qpvwy6.wUtggXLsVaDvuMpftWXvI43w.6JwRxe";

    private final UsuarioRepository repository;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    public AuthService(UsuarioRepository repository, PasswordEncoder encoder, JwtService jwt) {
        this.repository = repository;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    public LoginResponse login(LoginRequest req) {
        Usuario user = repository.findByEmailIgnoreCase(req.email().trim()).orElse(null);
        boolean ok = encoder.matches(req.senha(), user != null ? user.getSenhaHash() : DUMMY_HASH);
        if (user == null || !ok) {
            throw new InvalidCredentialsException(); // one generic message: never say which field was wrong
        }
        return new LoginResponse(jwt.gerarToken(user),
                new UsuarioDto(user.getId(), user.getNome(), user.getEmail(), user.getPerfil()));
    }

    public UsuarioDto me(Long userId) {
        Usuario user = repository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Usuário não encontrado."));
        return new UsuarioDto(user.getId(), user.getNome(), user.getEmail(), user.getPerfil());
    }
}
