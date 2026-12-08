package com.fleetflow.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CnpjTest {

  @Test
  @DisplayName("aceita CNPJ válido com ou sem pontuação e devolve só os dígitos")
  void normalizesValid() {
    assertThat(Cnpj.normalizeOrNull("11.222.333/0001-81")).isEqualTo("11222333000181");
    assertThat(Cnpj.normalizeOrNull(" 11222333000181 ")).isEqualTo("11222333000181");
    assertThat(Cnpj.normalizeOrNull("11.333.444/0001-65")).isEqualTo("11333444000165");
  }

  @Test
  @DisplayName("vazio vira nulo (CNPJ é opcional)")
  void blankIsNull() {
    assertThat(Cnpj.normalizeOrNull(null)).isNull();
    assertThat(Cnpj.normalizeOrNull("   ")).isNull();
  }

  @Test
  @DisplayName("recusa dígito verificador errado, tamanho errado, repetidos e letras")
  void rejectsInvalid() {
    for (String bad :
        new String[] {"11.222.333/0001-82", "1122233300018", "00000000000000", "11111111111111", "ab.cde.fgh/0001-81"}) {
      assertThatThrownBy(() -> Cnpj.normalizeOrNull(bad))
          .as(bad)
          .isInstanceOf(UnitException.class)
          .extracting(e -> ((UnitException) e).code())
          .isEqualTo(UnitException.INVALID_CNPJ);
    }
  }

  @Test
  @DisplayName("formata para exibição")
  void formats() {
    assertThat(Cnpj.format("11222333000181")).isEqualTo("11.222.333/0001-81");
    assertThat(Cnpj.format(null)).isEmpty();
  }
}
