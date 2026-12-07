package com.fleetflow.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.identity.RegistrationService.Command;
import com.fleetflow.identity.RegistrationService.Outcome;
import com.fleetflow.support.IdentityTestSupport;
import com.fleetflow.support.RecordingEmailSender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Limite de cadastros por IP e por e-mail. O limite por IP é reduzido para 2 só neste teste. */
@SpringBootTest(properties = "fleetflow.signup.max-per-ip=2")
class SignupRateLimitTest extends IdentityTestSupport {

  @Autowired RegistrationService registration;
  @Autowired RecordingEmailSender emails;

  private static Command command(String email, String ip) {
    return new Command("Empresa " + suffix(), "Maria Souza", email, STRONG_PASSWORD, true, ip);
  }

  @Test
  @DisplayName("o mesmo IP é bloqueado depois de 2 cadastros, e outro IP não é afetado")
  void blocksTheSameIpAfterTheLimit() {
    // O "IP" é só a chave do limite; um texto único evita colisão com outros testes.
    String ip = "ip-" + suffix();
    String first = "a-" + suffix() + "@teste.com.br";
    String second = "b-" + suffix() + "@teste.com.br";
    String third = "c-" + suffix() + "@teste.com.br";
    String fourth = "d-" + suffix() + "@teste.com.br";

    assertThat(registration.register(command(first, ip))).isEqualTo(Outcome.SUBMITTED);
    assertThat(registration.register(command(second, ip))).isEqualTo(Outcome.SUBMITTED);
    assertThat(registration.register(command(third, ip))).isEqualTo(Outcome.RATE_LIMITED);

    assertThat(emails.sentTo(third)).as("bloqueado: nada criado nem enviado").isEmpty();
    assertThat(identityService.findForLogin(third)).isEmpty();
    assertThat(registration.register(command(fourth, "ip-" + suffix())))
        .isEqualTo(Outcome.SUBMITTED);
  }

  @Test
  @DisplayName("o mesmo e-mail é limitado a 3 tentativas por hora, mesmo vindo de IPs diferentes")
  void blocksTheSameEmailAfterTheLimit() {
    String email = "alvo-" + suffix() + "@teste.com.br";

    assertThat(registration.register(command(email, "ip-" + suffix()))).isEqualTo(Outcome.SUBMITTED);
    assertThat(registration.register(command(email, "ip-" + suffix()))).isEqualTo(Outcome.SUBMITTED);
    assertThat(registration.register(command(email, "ip-" + suffix()))).isEqualTo(Outcome.SUBMITTED);
    assertThat(registration.register(command(email, "ip-" + suffix()))).isEqualTo(Outcome.RATE_LIMITED);

    assertThat(emails.sentTo(email)).as("só 3 e-mails chegam à vítima").hasSize(3);
  }
}
