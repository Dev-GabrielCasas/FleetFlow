package com.fleetflow.identity.internal;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Normalização e validação de e-mail.
 *
 * <p>O domínio PRECISA ter ponto: é isso que distingue um e-mail (admin/gestor) do login do
 * operador (usuario@slug, onde o slug não tem ponto). Ver ADR-016.
 */
public final class EmailAddresses {

  private static final int MAX_LENGTH = 254;
  private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s.]+(\\.[^@\\s.]+)+$");

  private EmailAddresses() {}

  /** Devolve o e-mail em minúsculas e sem espaços nas pontas, ou null se for inválido. */
  public static String normalizeOrNull(String email) {
    if (email == null) {
      return null;
    }
    String normalized = email.trim().toLowerCase(Locale.ROOT);
    if (normalized.length() > MAX_LENGTH || !EMAIL.matcher(normalized).matches()) {
      return null;
    }
    return normalized;
  }
}
