package com.fleetflow.shared.email;

/**
 * Porta de saída de e-mails. O restante do sistema só conhece esta interface, então trocar de
 * provedor (SMTP, API de um serviço de e-mail) é trocar uma implementação, sem tocar nas regras.
 */
public interface EmailSender {

  void send(EmailMessage message);
}
