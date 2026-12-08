package com.fleetflow.identity.internal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cifra os segredos TOTP guardados no banco (AES-256-GCM, do próprio JDK).
 *
 * <p>Por que cifrar: quem lê o banco (backup vazado, por exemplo) não consegue gerar códigos de
 * ninguém sem a chave, que fica no ambiente da aplicação. O id do usuário entra como "dado
 * associado": o segredo de um usuário colado na linha de outro não decifra.
 */
@Component
public class SecretCipher {

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String PREFIX = "v1:";

  private final SecretKeySpec key;

  public SecretCipher(@Value("${fleetflow.mfa.encryption-key}") String base64Key) {
    byte[] bytes;
    try {
      bytes = Base64.getDecoder().decode(base64Key.trim());
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("MFA_ENCRYPTION_KEY não é Base64 válido", e);
    }
    if (bytes.length != 32) {
      throw new IllegalStateException(
          "MFA_ENCRYPTION_KEY deve ter exatamente 32 bytes (em Base64); tem " + bytes.length);
    }
    this.key = new SecretKeySpec(bytes, "AES");
  }

  public String encrypt(String plain, UUID userId) {
    try {
      byte[] iv = new byte[12];
      RANDOM.nextBytes(iv); // IV novo a cada cifra: nunca repetir com a mesma chave
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
      cipher.updateAAD(userId.toString().getBytes(StandardCharsets.UTF_8));
      byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
      Base64.Encoder b64 = Base64.getEncoder();
      return PREFIX + b64.encodeToString(iv) + ":" + b64.encodeToString(encrypted);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Falha ao cifrar o segredo", e);
    }
  }

  public String decrypt(String stored, UUID userId) {
    try {
      if (!stored.startsWith(PREFIX)) {
        throw new IllegalArgumentException("Formato de segredo desconhecido");
      }
      String[] parts = stored.substring(PREFIX.length()).split(":");
      Base64.Decoder b64 = Base64.getDecoder();
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, b64.decode(parts[0])));
      cipher.updateAAD(userId.toString().getBytes(StandardCharsets.UTF_8));
      return new String(cipher.doFinal(b64.decode(parts[1])), StandardCharsets.UTF_8);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Não foi possível decifrar o segredo (chave ou usuário errado)", e);
    }
  }
}
