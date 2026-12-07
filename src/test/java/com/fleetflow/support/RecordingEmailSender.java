package com.fleetflow.support;

import com.fleetflow.shared.email.EmailMessage;
import com.fleetflow.shared.email.EmailSender;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** E-mail "de mentira" para testes: guarda o que seria enviado, para o teste ler o link. */
public class RecordingEmailSender implements EmailSender {

  private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

  private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

  @Override
  public void send(EmailMessage message) {
    sent.add(message);
  }

  public List<EmailMessage> sentTo(String address) {
    return sent.stream().filter(m -> m.to().equalsIgnoreCase(address)).toList();
  }

  /** Extrai o token do link de confirmação contido no corpo do e-mail. */
  public static String tokenIn(EmailMessage message) {
    Matcher matcher = TOKEN.matcher(message.body());
    if (!matcher.find()) {
      throw new AssertionError("Nenhum token no e-mail: " + message);
    }
    return matcher.group(1);
  }
}
