package com.fleetflow.identity.internal;

import java.security.SecureRandom;

/**
 * Gera a senha provisória do operador. O sistema escolhe (e não o administrador), para evitar
 * senhas fracas ou iguais para todo mundo. Alfabeto sem caracteres ambíguos (0/O, 1/l/I),
 * porque a senha costuma ser ditada ou digitada de um papel.
 */
public final class TemporaryPasswordGenerator {

  private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
  private static final int LENGTH = 12;
  private static final SecureRandom RANDOM = new SecureRandom();

  private TemporaryPasswordGenerator() {}

  public static String generate() {
    StringBuilder sb = new StringBuilder(LENGTH);
    for (int i = 0; i < LENGTH; i++) {
      sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
    }
    return sb.toString();
  }
}
