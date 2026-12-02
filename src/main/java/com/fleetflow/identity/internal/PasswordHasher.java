package com.fleetflow.identity.internal;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Hash de senha com Argon2id. Nunca escrevemos criptografia própria: só configuramos a do
 * Spring Security.
 *
 * <p>Parâmetros: 16 bytes de salt, hash de 32 bytes, paralelismo 1, 19 MiB de memória e 2
 * iterações, que é uma das combinações mínimas recomendadas pelo OWASP para Argon2id. O hash
 * gerado já carrega salt e parâmetros ("$argon2id$..."), então dá para aumentar o custo no futuro
 * sem invalidar senhas antigas.
 *
 * <p>Custo: cada verificação usa cerca de 19 MiB e algumas dezenas de milissegundos de CPU. É
 * proposital (é o que atrasa quem ataca), mas entra na conta de memória da JVM e reforça o limite
 * de tentativas de login.
 */
@Component
public class PasswordHasher {

  private final Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);

  public String hash(String rawPassword) {
    return encoder.encode(rawPassword);
  }

  public boolean matches(String rawPassword, String hash) {
    return encoder.matches(rawPassword, hash);
  }
}
