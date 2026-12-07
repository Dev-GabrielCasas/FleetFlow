package com.fleetflow.shared.email;

/** E-mail em texto simples. */
public record EmailMessage(String to, String subject, String body) {

  /** O corpo pode conter links com token: nunca vai para log. */
  @Override
  public String toString() {
    return "EmailMessage[subject=" + subject + "]";
  }
}
