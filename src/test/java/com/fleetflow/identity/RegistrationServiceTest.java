package com.fleetflow.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.RegistrationService.Command;
import com.fleetflow.identity.RegistrationService.ConfirmedAccount;
import com.fleetflow.identity.RegistrationService.Outcome;
import com.fleetflow.identity.internal.LegalDocuments;
import com.fleetflow.shared.db.AccountScope;
import com.fleetflow.shared.email.EmailMessage;
import com.fleetflow.support.IdentityTestSupport;
import com.fleetflow.support.RecordingEmailSender;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** US-01 (Cadastrar a empresa) e RF-01, no nível do serviço. */
class RegistrationServiceTest extends IdentityTestSupport {

  @Autowired RegistrationService registration;
  @Autowired RecordingEmailSender emails;
  @Autowired AccountScope scope;
  @PersistenceContext EntityManager em;

  /** IP aleatório por chamada: o limite por IP não interfere entre testes. */
  private static String randomIp() {
    UUID id = UUID.randomUUID();
    return "10." + (id.hashCode() & 0xFF) + "." + ((id.hashCode() >> 8) & 0xFF) + "."
        + ((id.getLeastSignificantBits() & 0xFF));
  }

  private static String newEmail() {
    return "maria-" + suffix() + "@teste.com.br";
  }

  private static Command command(String company, String email) {
    return new Command(company, "Maria Souza", email, STRONG_PASSWORD, true, randomIp());
  }

  @Test
  @DisplayName("cria conta e administrador, e envia o link de confirmação")
  void createsAccountAndAdminAndSendsConfirmation() {
    String email = newEmail();

    Outcome outcome = registration.register(command("Terra Alfa " + suffix(), email));

    assertThat(outcome).isEqualTo(Outcome.SUBMITTED);
    LoginCandidate admin = identityService.findForLogin(email).orElseThrow();
    assertThat(admin.role()).isEqualTo(Role.ADMIN);
    assertThat(admin.confirmed()).as("só ativa depois do link").isFalse();

    List<EmailMessage> sent = emails.sentTo(email);
    assertThat(sent).hasSize(1);
    assertThat(sent.getFirst().body()).contains("http://localhost:8080/cadastro/confirmar?token=");
  }

  @Test
  @DisplayName("o link confirma o e-mail uma única vez e revela o código da empresa")
  void confirmationActivatesTheAccountOnce() {
    String email = newEmail();
    String company = "Terra Beta " + suffix();
    registration.register(command(company, email));
    String token = RecordingEmailSender.tokenIn(emails.sentTo(email).getFirst());

    ConfirmedAccount confirmed = registration.confirmEmail(token).orElseThrow();

    assertThat(confirmed.companyName()).isEqualTo(company);
    assertThat(confirmed.slug()).startsWith("terra-beta-");
    assertThat(identityService.findForLogin(email).orElseThrow().confirmed()).isTrue();
    assertThat(registration.confirmEmail(token)).as("segundo uso do mesmo link").isEmpty();
  }

  @Test
  @DisplayName("e-mail já cadastrado: mesma resposta, nada novo é criado e o dono é avisado")
  void existingConfirmedEmailGetsANoticeAndNothingElse() {
    String email = newEmail();
    registration.register(command("Empresa Original " + suffix(), email));
    registration.confirmEmail(RecordingEmailSender.tokenIn(emails.sentTo(email).getFirst()));
    UUID originalAccount = identityService.findForLogin(email).orElseThrow().accountId();

    Outcome outcome = registration.register(command("Outra Empresa " + suffix(), email));

    assertThat(outcome).as("o usuário não percebe a diferença").isEqualTo(Outcome.SUBMITTED);
    assertThat(identityService.findForLogin(email).orElseThrow().accountId())
        .as("continua sendo a conta original")
        .isEqualTo(originalAccount);
    EmailMessage notice = emails.sentTo(email).getLast();
    assertThat(notice.subject()).contains("Tentativa de cadastro");
    assertThat(notice.body()).doesNotContain("token=");
  }

  @Test
  @DisplayName("e-mail cadastrado mas não confirmado: recebe um link novo e o antigo deixa de valer")
  void unconfirmedEmailGetsAFreshLink() {
    String email = newEmail();
    registration.register(command("Empresa " + suffix(), email));
    String firstToken = RecordingEmailSender.tokenIn(emails.sentTo(email).getFirst());

    registration.register(command("Empresa " + suffix(), email));

    assertThat(emails.sentTo(email)).hasSize(2);
    String secondToken = RecordingEmailSender.tokenIn(emails.sentTo(email).getLast());
    assertThat(secondToken).isNotEqualTo(firstToken);
    assertThat(registration.confirmEmail(firstToken)).isEmpty();
    assertThat(registration.confirmEmail(secondToken)).isPresent();
  }

  @Test
  @DisplayName("campos inválidos são todos apontados de uma vez, sem criar nada nem enviar e-mail")
  void invalidFieldsAreReportedTogether() {
    String email = "isto-nao-e-email";
    Command invalid = new Command("", "x", email, "123", false, randomIp());

    assertThatThrownBy(() -> registration.register(invalid))
        .isInstanceOfSatisfying(
            RegistrationValidationException.class,
            e -> {
              Set<String> fields =
                  e.problems().stream()
                      .map(RegistrationValidationException.FieldProblem::field)
                      .collect(Collectors.toSet());
              assertThat(fields)
                  .containsExactlyInAnyOrder(
                      "companyName", "adminName", "email", "password", "acceptTerms");
            });
    assertThat(emails.sentTo(email)).isEmpty();
  }

  @Test
  @DisplayName("grava a versão dos Termos aceita e quando (LGPD)")
  void termsAcceptanceIsRecorded() {
    String email = newEmail();
    registration.register(command("Empresa " + suffix(), email));
    UUID accountId = identityService.findForLogin(email).orElseThrow().accountId();

    Object[] row =
        scope.call(
            accountId,
            () ->
                (Object[])
                    em.createNativeQuery(
                            "select terms_version, terms_accepted_at is not null, full_name "
                                + "from app_user where email = :email")
                        .setParameter("email", email)
                        .getSingleResult());

    assertThat(row[0]).isEqualTo(LegalDocuments.CURRENT_VERSION);
    assertThat(row[1]).isEqualTo(true);
    assertThat(row[2]).isEqualTo("Maria Souza");
  }

  @Test
  @DisplayName("conta e administrador são atômicos: se o administrador falha, a conta não fica")
  void accountCreationRollsBackWhenTheAdminStepFails() {
    String slug = "atomico-" + suffix();

    assertThatThrownBy(
            () ->
                accountService.register(
                    "Empresa que falha",
                    slug,
                    account -> {
                      throw new IllegalStateException("falha ao criar o administrador");
                    }))
        .isInstanceOf(IllegalStateException.class);

    // Se a conta tivesse ficado gravada, o slug estaria ocupado e este registro falharia.
    AccountSummary retry = accountService.register("Empresa que funciona", slug);
    assertThat(retry.slug()).isEqualTo(slug);
  }

  @Test
  @DisplayName("empresas com o mesmo nome recebem códigos diferentes")
  void sameCompanyNameGetsDistinctSlugs() {
    String company = "Empresa Unica " + suffix();
    String emailA = newEmail();
    String emailB = newEmail();

    registration.register(command(company, emailA));
    registration.register(command(company, emailB));

    String slugA =
        registration
            .confirmEmail(RecordingEmailSender.tokenIn(emails.sentTo(emailA).getFirst()))
            .orElseThrow()
            .slug();
    String slugB =
        registration
            .confirmEmail(RecordingEmailSender.tokenIn(emails.sentTo(emailB).getFirst()))
            .orElseThrow()
            .slug();
    assertThat(slugA).isNotEqualTo(slugB);
    assertThat(slugB).startsWith(slugA + "-");
  }
}
