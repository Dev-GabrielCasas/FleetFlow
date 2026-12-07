package com.fleetflow.accounts;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SlugsTest {

  @Test
  @DisplayName("tira acentos, pontuação e espaços")
  void normalizesCompanyNames() {
    assertThat(Slugs.fromCompanyName("Construções São João Ltda."))
        .isEqualTo("construcoes-sao-joao-ltda");
    assertThat(Slugs.fromCompanyName("  Terra   Alfa  ")).isEqualTo("terra-alfa");
  }

  @Test
  @DisplayName("nomes curtos, vazios ou sem letras caem no padrão 'empresa'")
  void fallsBackWhenNothingUsable() {
    assertThat(Slugs.fromCompanyName("!!")).isEqualTo("empresa");
    assertThat(Slugs.fromCompanyName("ab")).isEqualTo("empresa");
    assertThat(Slugs.fromCompanyName(null)).isEqualTo("empresa");
    assertThat(Slugs.fromCompanyName("株式会社")).isEqualTo("empresa");
  }

  @Test
  @DisplayName("nomes longos são cortados sem deixar hífen no fim")
  void truncatesLongNames() {
    String slug = Slugs.fromCompanyName("Transportadora e Terraplenagem Santa Catarina do Sul Ltda");

    assertThat(slug).hasSizeLessThanOrEqualTo(30).doesNotEndWith("-").doesNotStartWith("-");
  }

  @Test
  @DisplayName("o sufixo aleatório mantém o slug dentro do formato aceito pelo banco")
  void suffixKeepsTheSlugValid() {
    String slug = Slugs.withRandomSuffix(Slugs.fromCompanyName("Terra Alfa"));

    assertThat(slug).matches("^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$").startsWith("terra-alfa-");
  }
}
