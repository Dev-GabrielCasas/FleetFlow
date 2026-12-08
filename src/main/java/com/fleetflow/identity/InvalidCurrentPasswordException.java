package com.fleetflow.identity;

/** A senha atual informada na troca de senha não confere. */
public class InvalidCurrentPasswordException extends RuntimeException {

  public InvalidCurrentPasswordException() {
    super("A senha atual não confere");
  }
}
