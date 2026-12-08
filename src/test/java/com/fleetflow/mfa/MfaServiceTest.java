package com.fleetflow.mfa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.InvalidMfaCodeException;
import com.fleetflow.identity.MfaLockedException;
import com.fleetflow.identity.MfaService;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.UserSummary;
import com.fleetflow.identity.internal.Base32;
import com.fleetflow.identity.internal.Totp;
import com.fleetflow.shared.db.AccountScope;
import com.fleetflow.support.IdentityTestSupport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class MfaServiceTest extends IdentityTestSupport {

  @Autowired MfaService mfa;
  @Autowired AccountScope scope;
  @PersistenceContext EntityManager em;

  private UserSummary admin;
  private AccountSummary account;

  private String enroll() {
    account = newAccount("mfa");
    admin =
        identityService.createWithEmail(
            account.id(), Role.ADMIN, "mfa-" + suffix() + "@teste.com.br", STRONG_PASSWORD);
    return mfa.beginEnrollment(account.id(), admin.id(), "label").secret();
  }

  private static String currentCode(String secret) {
    return Totp.code(Base32.decode(secret), Totp.stepAt(System.currentTimeMillis()));
  }

  /** Um código que com certeza NÃO confere (de um intervalo bem no passado). */
  private static String wrongCode(String secret) {
    return Totp.code(Base32.decode(secret), 1L);
  }

  @Test
  @DisplayName("o segredo fica cifrado no banco e a configuração é retomável")
  void secretIsEncryptedAtRest() {
    String secret = enroll();

    Object stored =
        scope.call(
            account.id(),
            () ->
                em.createNativeQuery("select mfa_secret_enc from app_user where id = :id")
                    .setParameter("id", admin.id())
                    .getSingleResult());
    assertThat(stored.toString()).startsWith("v1:").doesNotContain(secret);
    assertThat(mfa.beginEnrollment(account.id(), admin.id(), "label").secret())
        .as("atualizar a página não troca o segredo")
        .isEqualTo(secret);
    assertThat(mfa.isEnabled(account.id(), admin.id())).isFalse();
  }

  @Test
  @DisplayName("só ativa com código certo; ao ativar nascem 10 códigos de recuperação")
  void confirmEnrollment() {
    String secret = enroll();

    assertThatThrownBy(() -> mfa.confirmEnrollment(account.id(), admin.id(), wrongCode(secret)))
        .isInstanceOf(InvalidMfaCodeException.class);
    assertThat(mfa.isEnabled(account.id(), admin.id())).isFalse();

    List<String> codes = mfa.confirmEnrollment(account.id(), admin.id(), currentCode(secret));

    assertThat(codes).hasSize(10).doesNotHaveDuplicates().allMatch(c -> c.matches("[A-Z2-7]{16}"));
    assertThat(mfa.isEnabled(account.id(), admin.id())).isTrue();
    assertThat(mfa.unusedRecoveryCodes(account.id(), admin.id())).isEqualTo(10);
  }

  @Test
  @DisplayName("o mesmo código TOTP não vale duas vezes (replay)")
  void totpCannotBeReplayed() {
    String secret = enroll();
    long step = Totp.stepAt(System.currentTimeMillis());
    String first = Totp.code(Base32.decode(secret), step);
    mfa.confirmEnrollment(account.id(), admin.id(), first);

    assertThat(mfa.verify(account.id(), admin.id(), first)).as("já usado na ativação").isFalse();
    String next = Totp.code(Base32.decode(secret), step + 1);
    assertThat(mfa.verify(account.id(), admin.id(), next)).isTrue();
    assertThat(mfa.verify(account.id(), admin.id(), next)).as("replay").isFalse();
  }

  @Test
  @DisplayName("código de recuperação vale uma vez, e aceita minúsculas e hífens")
  void recoveryCodeIsSingleUse() {
    String secret = enroll();
    String recovery = mfa.confirmEnrollment(account.id(), admin.id(), currentCode(secret)).get(0);
    String typed = recovery.substring(0, 4) + "-" + recovery.substring(4, 8).toLowerCase() + " " + recovery.substring(8);

    assertThat(mfa.verify(account.id(), admin.id(), typed)).isTrue();
    assertThat(mfa.verify(account.id(), admin.id(), recovery)).isFalse();
    assertThat(mfa.unusedRecoveryCodes(account.id(), admin.id())).isEqualTo(9);
  }

  @Test
  @DisplayName("5 códigos errados seguidos bloqueiam, até para o código certo (US-02)")
  void locksAfterFiveWrongCodes() {
    String secret = enroll();
    mfa.confirmEnrollment(account.id(), admin.id(), currentCode(secret));

    for (int i = 0; i < 5; i++) {
      assertThat(mfa.verify(account.id(), admin.id(), wrongCode(secret))).isFalse();
    }

    String correct = Totp.code(Base32.decode(secret), Totp.stepAt(System.currentTimeMillis()) + 1);
    assertThatThrownBy(() -> mfa.verify(account.id(), admin.id(), correct))
        .isInstanceOf(MfaLockedException.class);
  }

  @Test
  @DisplayName("um usuário de outra conta não consegue usar o MFA alheio")
  void otherAccountsAreIsolated() {
    String secret = enroll();
    mfa.confirmEnrollment(account.id(), admin.id(), currentCode(secret));
    AccountSummary other = newAccount("outra");

    // Com o contexto de outra conta, o RLS esconde o usuário: nada confere.
    assertThat(mfa.isEnabled(other.id(), admin.id())).isFalse();
    assertThat(mfa.verify(other.id(), admin.id(), "123456")).isFalse();
  }
}
