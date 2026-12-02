package com.fleetflow.identity;

/** O e-mail já está em uso. (Será mapeada para problem details na camada web.) */
public class EmailAlreadyUsedException extends RuntimeException {

  public EmailAlreadyUsedException() {
    super("O e-mail já está em uso");
  }
}
