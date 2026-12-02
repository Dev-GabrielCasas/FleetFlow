package com.fleetflow.identity;

/** A senha não atende à política. A mensagem é segura para mostrar ao usuário. */
public class WeakPasswordException extends IllegalArgumentException {

  public WeakPasswordException(String message) {
    super(message);
  }
}
