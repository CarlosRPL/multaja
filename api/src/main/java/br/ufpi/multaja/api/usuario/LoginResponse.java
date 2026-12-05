package br.ufpi.multaja.api.usuario;

public record LoginResponse(String token, UsuarioDto usuario) {}
