package com.fleetflow.identity.internal;

import com.fleetflow.identity.WeakPasswordException;
import java.util.Locale;

/**
 * Política de senha (US-01 "senha válida").
 *
 * <p>Seguimos a linha das recomendações atuais (NIST/OWASP): comprimento mínimo e máximo, sem
 * regras absurdas de "1 maiúscula + 1 símbolo". O máximo existe porque hash de senha é caro:
 * aceitar senhas gigantes seria um convite a ataque de negação de serviço.
 */
public final class PasswordPolicy {

  public static final int MIN_LENGTH = 10;
  public static final int MAX_LENGTH = 128;

  private PasswordPolicy() {}

  /** @param identifiers e-mail/usuário da pessoa: a senha não pode conter a parte local deles */
  public static void validate(String raw, String... identifiers) {
    if (raw == null || raw.length() < MIN_LENGTH) {
      throw new WeakPasswordException("A senha deve ter pelo menos " + MIN_LENGTH + " caracteres");
    }
    if (raw.length() > MAX_LENGTH) {
      throw new WeakPasswordException("A senha deve ter no máximo " + MAX_LENGTH + " caracteres");
    }
    if (raw.chars().distinct().count() < 4) {
      throw new WeakPasswordException("A senha é muito repetitiva");
    }
    String lowered = raw.toLowerCase(Locale.ROOT);
    for (String identifier : identifiers) {
      if (identifier == null) {
        continue;
      }
      String part = identifier.toLowerCase(Locale.ROOT);
      int at = part.indexOf('@');
      if (at > 0) {
        part = part.substring(0, at);
      }
      if (part.length() >= 3 && lowered.contains(part)) {
        throw new WeakPasswordException("A senha não pode conter o seu e-mail ou usuário");
      }
    }
  }
}
