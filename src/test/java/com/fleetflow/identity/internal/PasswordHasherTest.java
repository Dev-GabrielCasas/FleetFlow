package com.fleetflow.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Teste unitário puro (sem Spring nem banco). */
class PasswordHasherTest {

  private final PasswordHasher hasher = new PasswordHasher();

  @Test
  @DisplayName("gera hash Argon2id que confere com a senha certa e recusa a errada")
  void hashesAndVerifies() {
    String hash = hasher.hash("Trator-Amarelo-2026");

    assertThat(hash).startsWith("$argon2id$").doesNotContain("Trator");
    assertThat(hasher.matches("Trator-Amarelo-2026", hash)).isTrue();
    assertThat(hasher.matches("trator-amarelo-2026", hash)).isFalse();
  }

  @Test
  @DisplayName("a mesma senha gera hashes diferentes (salt aleatório)")
  void usesRandomSalt() {
    assertThat(hasher.hash("Trator-Amarelo-2026")).isNotEqualTo(hasher.hash("Trator-Amarelo-2026"));
  }
}
