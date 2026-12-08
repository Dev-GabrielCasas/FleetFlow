package com.fleetflow.accounts;

/**
 * Regra de negócio do cadastro de empresas do grupo que impediu a ação. O {@code code} vira a
 * chave da mensagem na tela ({@code company.error.<code>}).
 */
public class UnitException extends RuntimeException {

  public static final String NOT_FOUND = "notfound";
  public static final String INVALID_NAME = "invalidname";
  public static final String INVALID_CNPJ = "invalidcnpj";
  public static final String DUPLICATE = "duplicate";

  private final String code;

  public UnitException(String code) {
    super(code);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
