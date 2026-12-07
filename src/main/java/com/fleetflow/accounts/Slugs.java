package com.fleetflow.accounts;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Gera o "código da empresa" (slug) a partir do nome. O slug aparece no login do operador
 * (usuario@slug, ADR-008), por isso é curto, em minúsculas e sem acento nem espaço.
 */
public final class Slugs {

  private static final int MAX_BASE_LENGTH = 30; // + "-xxxx" de sufixo = 35, dentro do limite de 40
  private static final String FALLBACK = "empresa";
  private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
  private static final SecureRandom RANDOM = new SecureRandom();

  private Slugs() {}

  /** "Construções São João Ltda." vira "construcoes-sao-joao-ltda". */
  public static String fromCompanyName(String companyName) {
    String ascii =
        Normalizer.normalize(companyName == null ? "" : companyName, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", ""); // remove os acentos separados pela normalização
    String slug = trimDashes(ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-"));
    if (slug.length() > MAX_BASE_LENGTH) {
      slug = trimDashes(slug.substring(0, MAX_BASE_LENGTH));
    }
    return slug.length() < 3 ? FALLBACK : slug;
  }

  /** Usado quando o slug "puro" já existe: "terra-alfa" vira "terra-alfa-k3x9". */
  public static String withRandomSuffix(String base) {
    StringBuilder suffix = new StringBuilder(4);
    for (int i = 0; i < 4; i++) {
      suffix.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
    }
    return base + "-" + suffix;
  }

  private static String trimDashes(String value) {
    return value.replaceAll("^-+|-+$", "");
  }
}
