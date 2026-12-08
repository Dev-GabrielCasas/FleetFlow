package com.fleetflow.identity;

/**
 * Regra de negócio da gestão de usuários que impediu a ação. O {@code code} vira a chave da
 * mensagem na tela ({@code users.error.<code>}), então o texto fica em messages.properties.
 */
public class UserManagementException extends RuntimeException {

  public static final String NOT_FOUND = "notfound";
  public static final String SELF = "self";
  public static final String OPERATOR_ONLY = "operatoronly";
  public static final String INVALID_NAME = "invalidname";

  private final String code;

  public UserManagementException(String code) {
    super(code);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
