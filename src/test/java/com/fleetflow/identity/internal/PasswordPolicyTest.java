package com.fleetflow.identity.internal;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.identity.WeakPasswordException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

  @Test
  @DisplayName("aceita senha longa e variada")
  void acceptsAGoodPassword() {
    assertThatCode(() -> PasswordPolicy.validate("Trator-Amarelo-2026", "dono@alfa.com.br"))
        .doesNotThrowAnyException();
  }

  @Test
  @DisplayName("recusa senha curta, longa demais ou repetitiva")
  void rejectsBadLengthAndRepetition() {
    assertThatThrownBy(() -> PasswordPolicy.validate("curta1"))
        .isInstanceOf(WeakPasswordException.class);
    assertThatThrownBy(() -> PasswordPolicy.validate(null))
        .isInstanceOf(WeakPasswordException.class);
    assertThatThrownBy(() -> PasswordPolicy.validate("x".repeat(129)))
        .isInstanceOf(WeakPasswordException.class);
    assertThatThrownBy(() -> PasswordPolicy.validate("aaaaaaaaaaaa"))
        .isInstanceOf(WeakPasswordException.class);
    assertThatThrownBy(() -> PasswordPolicy.validate("abababababab"))
        .isInstanceOf(WeakPasswordException.class);
  }

  @Test
  @DisplayName("recusa senha que contém o usuário ou a parte local do e-mail")
  void rejectsPasswordContainingTheIdentifier() {
    assertThatThrownBy(() -> PasswordPolicy.validate("Maria.Souza#2026", "maria.souza@alfa.com.br"))
        .isInstanceOf(WeakPasswordException.class);
    assertThatThrownBy(() -> PasswordPolicy.validate("joaozinho-2026-x", "joaozinho"))
        .isInstanceOf(WeakPasswordException.class);
  }
}
