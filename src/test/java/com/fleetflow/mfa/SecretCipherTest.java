package com.fleetflow.mfa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.identity.internal.QrCodes;
import com.fleetflow.identity.internal.SecretCipher;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SecretCipherTest {

  private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

  @Test
  @DisplayName("cifra e decifra; a cifra muda a cada vez e não contém o texto original")
  void roundTrip() {
    SecretCipher cipher = new SecretCipher(KEY);
    UUID user = UUID.randomUUID();

    String a = cipher.encrypt("JBSWY3DPEHPK3PXP", user);
    String b = cipher.encrypt("JBSWY3DPEHPK3PXP", user);

    assertThat(a).startsWith("v1:").doesNotContain("JBSWY3DPEHPK3PXP").isNotEqualTo(b);
    assertThat(cipher.decrypt(a, user)).isEqualTo("JBSWY3DPEHPK3PXP");
  }

  @Test
  @DisplayName("o segredo de um usuário não decifra para outro (dado associado)")
  void boundToTheUser() {
    SecretCipher cipher = new SecretCipher(KEY);
    String stored = cipher.encrypt("JBSWY3DPEHPK3PXP", UUID.randomUUID());

    assertThatThrownBy(() -> cipher.decrypt(stored, UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName("chave com tamanho errado ou inválida impede a aplicação de subir")
  void rejectsBadKeys() {
    assertThatThrownBy(() -> new SecretCipher(Base64.getEncoder().encodeToString(new byte[16])))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("32 bytes");
    assertThatThrownBy(() -> new SecretCipher("isto não é base64 !!"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName("o QR code é uma imagem PNG embutida")
  void qrCodeIsAPng() {
    String uri = QrCodes.pngDataUri("otpauth://totp/FleetFlow:x?secret=ABCDEFGH&issuer=FleetFlow");

    assertThat(uri).startsWith("data:image/png;base64,");
    byte[] png = Base64.getDecoder().decode(uri.substring("data:image/png;base64,".length()));
    assertThat(png[1]).isEqualTo((byte) 'P'); // assinatura PNG: 0x89 'P' 'N' 'G'
    assertThat(png[2]).isEqualTo((byte) 'N');
  }
}
