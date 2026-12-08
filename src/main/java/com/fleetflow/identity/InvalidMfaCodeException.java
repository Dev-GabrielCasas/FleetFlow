package com.fleetflow.identity;

/** O código informado (do aplicativo ou de recuperação) não confere. */
public class InvalidMfaCodeException extends RuntimeException {

  public InvalidMfaCodeException() {
    super("Código inválido");
  }
}
