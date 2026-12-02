package com.fleetflow.identity;

import java.util.UUID;

/**
 * Resultado da busca de login: quem é o dono do login e o hash para conferir a senha.
 * "confirmed": e-mail confirmado (operadores não têm e-mail, então já nascem confirmados).
 */
public record LoginCandidate(
    UUID userId,
    UUID accountId,
    Role role,
    String passwordHash,
    boolean active,
    boolean confirmed,
    boolean mustChangePassword) {

  /** Sem o hash: um log descuidado não pode vazar a credencial. */
  @Override
  public String toString() {
    return "LoginCandidate[userId=" + userId + ", accountId=" + accountId + ", role=" + role + "]";
  }
}
