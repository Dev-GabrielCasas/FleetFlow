package com.fleetflow.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.internal.Base32;
import com.fleetflow.identity.internal.Totp;
import com.fleetflow.identity.internal.security.AuthenticatedUser;
import com.fleetflow.support.IdentityTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Gestão de usuários contra o banco real (RLS incluso), com o "usuário logado" simulado. */
class UserAdminServiceTest extends IdentityTestSupport {

  @Autowired UserAdminService admin;
  @Autowired MfaService mfa;

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  private static void loginAs(UserSummary user) {
    AuthenticatedUser principal =
        new AuthenticatedUser(
            user.id(), user.accountId(), user.role(), String.valueOf(user.email()), false);
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
  }

  private UserSummary newAdmin(AccountSummary account) {
    UserSummary a =
        identityService.createWithEmail(
            account.id(), Role.ADMIN, "adm-" + suffix() + "@teste.com.br", STRONG_PASSWORD);
    identityService.markEmailVerified(account.id(), a.id());
    return a;
  }

  @Test
  @DisplayName("operador e gestor não gerenciam usuários")
  void onlyAdminManagesUsers() {
    AccountSummary account = newAccount("perm");
    CreatedOperator op = identityService.createOperator(account.id(), "joao", "João");
    loginAs(op.user());
    assertThatThrownBy(() -> admin.list()).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> admin.createOperator("maria", "Maria"))
        .isInstanceOf(AccessDeniedException.class);

    UserSummary manager =
        identityService.createWithEmail(
            account.id(), Role.MANAGER, "ger-" + suffix() + "@teste.com.br", STRONG_PASSWORD);
    loginAs(manager);
    assertThatThrownBy(() -> admin.deactivate(op.user().id()))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("admin cria operador com nome, vê na lista e não repete o usuário")
  void createsAndListsOperators() {
    AccountSummary account = newAccount("lista");
    loginAs(newAdmin(account));

    CreatedOperator created = admin.createOperator("Joao.Silva", "  João da Silva ");

    assertThat(created.temporaryPassword()).hasSize(12);
    assertThat(created.user().username()).isEqualTo("joao.silva");
    assertThat(created.user().fullName()).isEqualTo("João da Silva");
    assertThat(created.user().mustChangePassword()).isTrue();
    assertThat(admin.list()).extracting(m -> m.user().id()).contains(created.user().id());

    assertThatThrownBy(() -> admin.createOperator("joao.silva", "Outro"))
        .isInstanceOf(UsernameAlreadyUsedException.class);
    assertThatThrownBy(() -> admin.createOperator("maria", "   "))
        .isInstanceOf(UserManagementException.class)
        .extracting(e -> ((UserManagementException) e).code())
        .isEqualTo(UserManagementException.INVALID_NAME);
  }

  @Test
  @DisplayName("admin de uma empresa não enxerga nem altera usuários de outra (RLS)")
  void isolatedBetweenAccounts() {
    AccountSummary a = newAccount("iso-a");
    AccountSummary b = newAccount("iso-b");
    CreatedOperator victim = identityService.createOperator(a.id(), "vitima", "Vítima");

    loginAs(newAdmin(b));
    assertThat(admin.list()).extracting(m -> m.user().id()).doesNotContain(victim.user().id());
    UUID id = victim.user().id();
    for (Runnable attack :
        new Runnable[] {
          () -> admin.deactivate(id),
          () -> admin.activate(id),
          () -> admin.resetOperatorPassword(id),
          () -> admin.resetMfa(id)
        }) {
      assertThatThrownBy(attack::run)
          .isInstanceOf(UserManagementException.class)
          .extracting(e -> ((UserManagementException) e).code())
          .isEqualTo(UserManagementException.NOT_FOUND);
    }
    assertThat(identityService.findUser(a.id(), id).orElseThrow().active()).isTrue();
  }

  @Test
  @DisplayName("desativar bloqueia o usuário, reativar devolve; ninguém desativa a si mesmo")
  void deactivateAndActivate() {
    AccountSummary account = newAccount("ativo");
    UserSummary self = newAdmin(account);
    CreatedOperator op = identityService.createOperator(account.id(), "pedro", "Pedro");
    loginAs(self);

    assertThatThrownBy(() -> admin.deactivate(self.id()))
        .isInstanceOf(UserManagementException.class)
        .extracting(e -> ((UserManagementException) e).code())
        .isEqualTo(UserManagementException.SELF);

    admin.deactivate(op.user().id());
    assertThat(identityService.findUser(account.id(), op.user().id()).orElseThrow().active())
        .isFalse();
    admin.activate(op.user().id());
    assertThat(identityService.findUser(account.id(), op.user().id()).orElseThrow().active())
        .isTrue();
  }

  @Test
  @DisplayName("nova senha do operador: a antiga deixa de valer e a troca volta a ser obrigatória")
  void resetsOperatorPassword() {
    AccountSummary account = newAccount("senha");
    UserSummary self = newAdmin(account);
    CreatedOperator op = identityService.createOperator(account.id(), "ana", "Ana");
    String newPassword = "Escavadeira-Nova-" + suffix();
    identityService.changePassword(account.id(), op.user().id(), op.temporaryPassword(), newPassword);
    assertThat(identityService.findUser(account.id(), op.user().id()).orElseThrow().mustChangePassword())
        .isFalse();
    loginAs(self);

    String temporary = admin.resetOperatorPassword(op.user().id());

    String login = "ana@" + account.slug();
    assertThat(identityService.authenticate(login, temporary)).isPresent();
    assertThat(identityService.authenticate(login, newPassword)).isEmpty();
    assertThat(identityService.findUser(account.id(), op.user().id()).orElseThrow().mustChangePassword())
        .isTrue();

    assertThatThrownBy(() -> admin.resetOperatorPassword(self.id()))
        .isInstanceOf(UserManagementException.class)
        .extracting(e -> ((UserManagementException) e).code())
        .isEqualTo(UserManagementException.OPERATOR_ONLY);
  }

  @Test
  @DisplayName("redefinir o MFA remove a verificação em duas etapas do usuário")
  void resetsMfa() {
    AccountSummary account = newAccount("mfa");
    UserSummary self = newAdmin(account);
    CreatedOperator op = identityService.createOperator(account.id(), "carlos", "Carlos");

    MfaService.Enrollment enrollment = mfa.beginEnrollment(account.id(), op.user().id(), "carlos");
    String code =
        Totp.code(Base32.decode(enrollment.secret()), Totp.stepAt(System.currentTimeMillis()));
    mfa.confirmEnrollment(account.id(), op.user().id(), code);
    assertThat(mfa.isEnabled(account.id(), op.user().id())).isTrue();

    loginAs(self);
    assertThat(admin.list())
        .filteredOn(m -> m.user().id().equals(op.user().id()))
        .singleElement()
        .satisfies(m -> assertThat(m.mfaEnabled()).isTrue());

    admin.resetMfa(op.user().id());

    assertThat(mfa.isEnabled(account.id(), op.user().id())).isFalse();
    assertThat(mfa.unusedRecoveryCodes(account.id(), op.user().id())).isZero();
    assertThatThrownBy(() -> admin.resetMfa(self.id()))
        .isInstanceOf(UserManagementException.class)
        .extracting(e -> ((UserManagementException) e).code())
        .isEqualTo(UserManagementException.SELF);
  }
}
