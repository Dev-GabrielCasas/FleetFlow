package com.fleetflow.accounts;

/** CNPJ: normaliza (só dígitos), confere os dígitos verificadores e formata para exibição. */
public final class Cnpj {

  private static final int[] WEIGHTS_1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
  private static final int[] WEIGHTS_2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

  private Cnpj() {}

  /**
   * @return os 14 dígitos, ou null se o texto estiver vazio
   * @throws UnitException se não for um CNPJ válido
   */
  public static String normalizeOrNull(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String digits = text.replaceAll("[.\\-/\\s]", "");
    if (!digits.matches("\\d{14}") || digits.chars().distinct().count() == 1) {
      throw new UnitException(UnitException.INVALID_CNPJ);
    }
    int first = checkDigit(digits, WEIGHTS_1);
    int second = checkDigit(digits, WEIGHTS_2);
    if (digits.charAt(12) - '0' != first || digits.charAt(13) - '0' != second) {
      throw new UnitException(UnitException.INVALID_CNPJ);
    }
    return digits;
  }

  /** 11222333000181 -> 11.222.333/0001-81 (outro valor volta como veio; null vira vazio). */
  public static String format(String digits) {
    if (digits == null) {
      return "";
    }
    if (!digits.matches("\\d{14}")) {
      return digits;
    }
    return digits.substring(0, 2)
        + "."
        + digits.substring(2, 5)
        + "."
        + digits.substring(5, 8)
        + "/"
        + digits.substring(8, 12)
        + "-"
        + digits.substring(12);
  }

  private static int checkDigit(String digits, int[] weights) {
    int sum = 0;
    for (int i = 0; i < weights.length; i++) {
      sum += (digits.charAt(i) - '0') * weights[i];
    }
    int rest = sum % 11;
    return rest < 2 ? 0 : 11 - rest;
  }
}
