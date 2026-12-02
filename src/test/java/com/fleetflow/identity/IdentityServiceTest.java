package com.fleetflow.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.support.IdentityTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Criação de usuários e busca de login (ADR-008 e ADR-016). */
class IdentityServiceTest extends IdentityTestSupport {

  @Test
  @DisplayName("admin é achado pelo e-mail, sem diferenciar maiúsculas e espaços")
  void findsAdminByEmail() {
    AccountSummary account = newAccount("alfa");
    String email = "dono-" + suffix() + "@alfa.com.br";
    UserSummary admin =
        identityService.createWithEmail(account.id(), Role.ADMIN, email, STRONG_PASSWORD);

    LoginCandidate found = identityService.findForLogin("  " + email.toUpperCase() + " ").orElseThrow();

    assertThat(found.userId()).isEqualTo(admin.id());
    assertThat(found.accountId()).isEqualTo(account.id());
    assertThat(found.role()).isEqualTo(Role.ADMIN);
    assertThat(found.active()).isTrue();
    assertThat(found.confirmed()).as("e-mail ainda não confirmado").isFalse();
    assertThat(found.passwordHash()).startsWith("$argon2id$").doesNotContain(STRONG_PASSWORD);
  }

  @Test
  @DisplayName("confirmar o e-mail muda o estado de 'confirmed'")
  void emailConfirmationIsReflectedInLogin() {
    AccountSummary account = newAccount("alfa");
    String email = "dono-" + suffix() + "@alfa.com.br";
    UserSummary admin =
        identityService.createWithEmail(account.id(), Role.ADMIN, email, STRONG_PASSWORD);

    identityService.markEmailVerified(account.id(), admin.id());

    assertThat(identityService.findForLogin(email).orElseThrow().confirmed()).isTrue();
  }

  @Test
  @DisplayName("a senha confere com o hash guardado, e a errada não")
  void passwordIsVerifiedAgainstHash() {
    AccountSummary account = newAccount("alfa");
    String email = "dono-" + suffix() + "@alfa.com.br";
    identityService.createWithEmail(account.id(), Role.MANAGER, email, STRONG_PASSWORD);

    LoginCandidate found = identityService.findForLogin(email).orElseThrow();

    assertThat(identityService.passwordMatches(STRONG_PASSWORD, found.passwordHash())).isTrue();
    assertThat(identityService.passwordMatches("senha-errada-123", found.passwordHash())).isFalse();
  }

  @Test
  @DisplayName("operador entra por usuario@slug e nasce com senha provisória de troca obrigatória")
  void operatorLoginUsesUsernameAtSlug() {
    AccountSummary account = newAccount("alfa");

    CreatedOperator created = identityService.createOperator(account.id(), "joao");

    LoginCandidate found = identityService.findForLogin("joao@" + account.slug()).orElseThrow();
    assertThat(found.userId()).isEqualTo(created.user().id());
    assertThat(found.role()).isEqualTo(Role.OPERATOR);
    assertThat(found.confirmed()).as("operador não tem e-mail a confirmar").isTrue();
    assertThat(found.mustChangePassword()).isTrue();
    assertThat(created.temporaryPassword()).hasSize(12);
    assertThat(identityService.passwordMatches(created.temporaryPassword(), found.passwordHash()))
        .isTrue();
  }

  @Test
  @DisplayName("o mesmo usuário pode existir em duas contas, e o slug decide qual é")
  void sameUsernameInTwoAccountsIsResolvedBySlug() {
    AccountSummary a = newAccount("alfa");
    AccountSummary b = newAccount("beta");
    identityService.createOperator(a.id(), "joao");
    identityService.createOperator(b.id(), "joao");

    assertThat(identityService.findForLogin("joao@" + a.slug()).orElseThrow().accountId())
        .isEqualTo(a.id());
    assertThat(identityService.findForLogin("joao@" + b.slug()).orElseThrow().accountId())
        .isEqualTo(b.id());
  }

  @Test
  @DisplayName("logins desconhecidos ou malformados não encontram ninguém")
  void unknownLoginsFindNobody() {
    AccountSummary account = newAccount("alfa");
    identityService.createOperator(account.id(), "joao");

    assertThat(identityService.findForLogin("naoexiste@empresa.com.br")).isEmpty();
    assertThat(identityService.findForLogin("joao@slug-que-nao-existe")).isEmpty();
    assertThat(identityService.findForLogin("maria@" + account.slug())).isEmpty();
    assertThat(identityService.findForLogin("sem-arroba")).isEmpty();
    assertThat(identityService.findForLogin("@" + account.slug())).isEmpty();
    assertThat(identityService.findForLogin("joao@")).isEmpty();
    assertThat(identityService.findForLogin("")).isEmpty();
    assertThat(identityService.findForLogin(null)).isEmpty();
  }

  @Test
  @DisplayName("e-mail repetido e usuário repetido na mesma conta são recusados")
  void duplicatesAreRejected() {
    AccountSummary a = newAccount("alfa");
    AccountSummary b = newAccount("beta");
    String email = "dono-" + suffix() + "@alfa.com.br";
    identityService.createWithEmail(a.id(), Role.ADMIN, email, STRONG_PASSWORD);
    identityService.createOperator(a.id(), "joao");

    // e-mail é único no sistema inteiro, inclusive entre contas
    assertThatThrownBy(
            () -> identityService.createWithEmail(b.id(), Role.ADMIN, email, STRONG_PASSWORD))
        .isInstanceOf(EmailAlreadyUsedException.class);
    // usuário é único só dentro da conta
    assertThatThrownBy(() -> identityService.createOperator(a.id(), "joao"))
        .isInstanceOf(UsernameAlreadyUsedException.class);
    assertThat(identityService.createOperator(b.id(), "joao")).isNotNull();
  }

  @Test
  @DisplayName("senha fraca, e-mail inválido e usuário inválido são recusados antes do banco")
  void invalidInputIsRejected() {
    AccountSummary account = newAccount("alfa");

    assertThatThrownBy(
            () ->
                identityService.createWithEmail(
                    account.id(), Role.ADMIN, "dono@alfa.com.br", "curta"))
        .isInstanceOf(WeakPasswordException.class);
    assertThatThrownBy(
            () ->
                identityService.createWithEmail(
                    account.id(), Role.ADMIN, "sem-dominio@localhost", STRONG_PASSWORD))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> identityService.createOperator(account.id(), "Jo"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> identityService.createOperator(account.id(), "joao@x"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
