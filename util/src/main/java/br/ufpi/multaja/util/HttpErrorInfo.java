package br.ufpi.multaja.util;

import java.time.Instant;

public record HttpErrorInfo(Instant timestamp, int status, String error, String message, String path) {}
