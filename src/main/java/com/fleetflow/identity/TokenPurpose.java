package com.fleetflow.identity;

/** Para que serve um token de e-mail. Um token de um tipo não vale para o outro. */
public enum TokenPurpose {
  EMAIL_CONFIRMATION,
  PASSWORD_RESET
}
