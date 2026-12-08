package com.fleetflow.identity;

/** Erros demais seguidos: a verificação fica bloqueada por um tempo (US-02). */
public class MfaLockedException extends RuntimeException {

  public MfaLockedException() {
    super("Verificação bloqueada temporariamente");
  }
}
