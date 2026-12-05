package br.ufpi.multaja.api.usuario;

/** Unit contract shared with Phase 2 (notificacao-service reads it via /internal/unidades/{id}). */
public record UnidadeDto(Long id, String codigo, Long proprietarioId) {}
