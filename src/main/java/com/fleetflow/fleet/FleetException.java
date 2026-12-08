package com.fleetflow.fleet;

/**
 * Regra de negócio do cadastro de frota que impediu a ação. O {@code code} vira a chave da mensagem
 * na tela ({@code fleet.error.<code>}), então o texto fica em messages.properties.
 */
public class FleetException extends RuntimeException {

  public static final String NOT_FOUND = "notfound";
  public static final String INVALID_CODE = "invalidcode";
  public static final String INVALID_NAME = "invalidname";
  public static final String INVALID_TYPE = "invalidtype";
  public static final String INVALID_MODEL = "invalidmodel";
  public static final String INVALID_HOUR_METER = "invalidhourmeter";
  public static final String DUPLICATE = "duplicate";
  public static final String LIMIT_REACHED = "limit";

  private final String code;

  public FleetException(String code) {
    super(code);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
