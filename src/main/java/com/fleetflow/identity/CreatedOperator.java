package com.fleetflow.identity;

/**
 * Operador recém-criado, com a senha provisória em texto. Essa é a ÚNICA vez em que a senha
 * existe em claro: o administrador a repassa ao operador, que precisa trocá-la no 1º acesso.
 */
public record CreatedOperator(UserSummary user, String temporaryPassword) {

  @Override
  public String toString() {
    return "CreatedOperator[user=" + user + "]";
  }
}
