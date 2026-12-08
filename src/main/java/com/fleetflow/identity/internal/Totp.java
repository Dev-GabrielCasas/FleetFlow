package com.fleetflow.identity.internal;

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Senha de uso único baseada em tempo (TOTP, RFC 6238) com os parâmetros que TODOS os aplicativos
 * autenticadores (Google Authenticator, Microsoft Authenticator, Authy...) entendem: HMAC-SHA1,
 * 6 dígitos, intervalo de 30 s.
 *
 * <p>A criptografia (HMAC) é a do JDK; aqui só montamos o algoritmo padrão, que tem poucas linhas e
 * é conferido nos testes com os vetores oficiais da RFC. Por isso não precisamos de biblioteca.
 */
public final class Totp {

  public static final int STEP_SECONDS = 30;
  private static final int DIGITS_MOD = 1_000_000; // 6 dígitos
  private static final SecureRandom RANDOM = new SecureRandom();

  private Totp() {}

  /** 160 bits aleatórios: o tamanho recomendado pela RFC para HMAC-SHA1. */
  public static byte[] newSecret() {
    byte[] secret = new byte[20];
    RANDOM.nextBytes(secret);
    return secret;
  }

  /** Intervalo de 30 s em que o instante cai (contado desde 1970). */
  public static long stepAt(long epochMillis) {
    return epochMillis / 1000 / STEP_SECONDS;
  }

  /** O código de 6 dígitos de um intervalo. */
  public static String code(byte[] secret, long step) {
    try {
      Mac mac = Mac.getInstance("HmacSHA1");
      mac.init(new SecretKeySpec(secret, "HmacSHA1"));
      byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
      int offset = hash[hash.length - 1] & 0x0f; // "dynamic truncation" da RFC 4226
      int binary =
          ((hash[offset] & 0x7f) << 24)
              | ((hash[offset + 1] & 0xff) << 16)
              | ((hash[offset + 2] & 0xff) << 8)
              | (hash[offset + 3] & 0xff);
      return String.format("%06d", binary % DIGITS_MOD);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HmacSHA1 indisponível", e);
    }
  }

  /**
   * Confere o código aceitando o intervalo atual e um para cada lado (relógios do celular e do
   * servidor nunca batem exatamente). Devolve o intervalo que bateu, para o chamador impedir o
   * reaproveitamento do mesmo código.
   */
  public static OptionalLong matchingStep(String base32Secret, String code, long nowMillis) {
    if (code == null || !code.matches("\\d{6}")) {
      return OptionalLong.empty();
    }
    byte[] secret = Base32.decode(base32Secret);
    long current = stepAt(nowMillis);
    OptionalLong match = OptionalLong.empty();
    for (long step = current - 1; step <= current + 1; step++) {
      // Compara os três, sem parar no primeiro: o tempo não depende de qual intervalo acertou.
      boolean equal =
          MessageDigest.isEqual(
              code(secret, step).getBytes(StandardCharsets.UTF_8),
              code.getBytes(StandardCharsets.UTF_8));
      if (equal && match.isEmpty()) {
        match = OptionalLong.of(step);
      }
    }
    return match;
  }

  /** Endereço que o QR code (ou o toque no celular) entrega ao aplicativo autenticador. */
  public static String otpauthUri(String issuer, String accountLabel, String base32Secret) {
    return "otpauth://totp/"
        + encode(issuer + ":" + accountLabel)
        + "?secret="
        + base32Secret
        + "&issuer="
        + encode(issuer)
        + "&algorithm=SHA1&digits=6&period="
        + STEP_SECONDS;
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
  }
}
