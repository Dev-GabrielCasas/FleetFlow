package com.fleetflow.mfa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.identity.internal.Base32;
import com.fleetflow.identity.internal.Totp;
import java.nio.charset.StandardCharsets;
import java.util.OptionalLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Confere o TOTP contra os vetores oficiais da RFC 6238 e o Base32 contra a RFC 4648. */
class TotpTest {

  // Segredo de teste da RFC 6238 (SHA-1): a string ASCII "12345678901234567890".
  private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

  @Test
  @DisplayName("vetores da RFC 6238 (SHA-1): os 6 últimos dígitos dos códigos de 8 dígitos")
  void rfc6238Vectors() {
    // tempo (s) -> código de 8 dígitos da RFC; usamos 6 dígitos, que são os últimos 6.
    assertThat(Totp.code(RFC_SECRET, 59L / 30)).isEqualTo("287082");
    assertThat(Totp.code(RFC_SECRET, 1111111109L / 30)).isEqualTo("081804");
    assertThat(Totp.code(RFC_SECRET, 1111111111L / 30)).isEqualTo("050471");
    assertThat(Totp.code(RFC_SECRET, 1234567890L / 30)).isEqualTo("005924");
    assertThat(Totp.code(RFC_SECRET, 2000000000L / 30)).isEqualTo("279037");
    assertThat(Totp.code(RFC_SECRET, 20000000000L / 30)).isEqualTo("353130");
  }

  @Test
  @DisplayName("Base32 bate com os exemplos da RFC 4648 (sem preenchimento) e volta ao original")
  void base32Vectors() {
    assertThat(Base32.encode("f".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MY");
    assertThat(Base32.encode("fo".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXQ");
    assertThat(Base32.encode("foo".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6");
    assertThat(Base32.encode("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
    assertThat(new String(Base32.decode("MZXW6YTBOI"), StandardCharsets.US_ASCII)).isEqualTo("foobar");
    assertThat(new String(Base32.decode("mzxw 6ytb-oi=="), StandardCharsets.US_ASCII)).isEqualTo("foobar");
    assertThatThrownBy(() -> Base32.decode("1!")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("aceita o intervalo atual e um para cada lado, mas não mais que isso")
  void acceptsOnlyAdjacentSteps() {
    String secret = Base32.encode(RFC_SECRET);
    long now = 1111111111L * 1000; // intervalo 37037037
    long step = Totp.stepAt(now);

    assertThat(Totp.matchingStep(secret, Totp.code(RFC_SECRET, step), now)).hasValue(step);
    assertThat(Totp.matchingStep(secret, Totp.code(RFC_SECRET, step - 1), now)).hasValue(step - 1);
    assertThat(Totp.matchingStep(secret, Totp.code(RFC_SECRET, step + 1), now)).hasValue(step + 1);
    assertThat(Totp.matchingStep(secret, Totp.code(RFC_SECRET, step - 2), now)).isEqualTo(OptionalLong.empty());
    assertThat(Totp.matchingStep(secret, Totp.code(RFC_SECRET, step + 2), now)).isEqualTo(OptionalLong.empty());
  }

  @Test
  @DisplayName("formato inválido nunca confere")
  void rejectsMalformedCodes() {
    String secret = Base32.encode(RFC_SECRET);
    assertThat(Totp.matchingStep(secret, null, 0)).isEmpty();
    assertThat(Totp.matchingStep(secret, "12345", 0)).isEmpty();
    assertThat(Totp.matchingStep(secret, "abcdef", 0)).isEmpty();
  }

  @Test
  @DisplayName("o endereço otpauth leva segredo, emissor e parâmetros padrão")
  void otpauthUri() {
    String uri = Totp.otpauthUri("FleetFlow", "joao@frota-1", "ABCDEFGH");

    assertThat(uri)
        .startsWith("otpauth://totp/FleetFlow%3Ajoao%40frota-1?")
        .contains("secret=ABCDEFGH")
        .contains("issuer=FleetFlow")
        .contains("digits=6")
        .contains("period=30");
  }

  @Test
  @DisplayName("segredo novo tem 160 bits e nunca se repete")
  void newSecretsAreRandom() {
    assertThat(Totp.newSecret()).hasSize(20).isNotEqualTo(Totp.newSecret());
  }
}
