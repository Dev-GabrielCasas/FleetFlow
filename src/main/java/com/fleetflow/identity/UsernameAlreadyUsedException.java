package com.fleetflow.identity;

/** O nome de usuário já está em uso nesta conta. (Será mapeada para problem details na camada web.) */
public class UsernameAlreadyUsedException extends RuntimeException {

  public UsernameAlreadyUsedException() {
    super("O nome de usuário já está em uso nesta conta");
  }
}
