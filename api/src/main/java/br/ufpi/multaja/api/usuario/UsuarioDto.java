package br.ufpi.multaja.api.usuario;

public record UsuarioDto(Long id, String nome, String email, Perfil perfil) {}
