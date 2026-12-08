package com.fleetflow.identity;

import com.fleetflow.identity.internal.AppUser;
import com.fleetflow.identity.internal.AppUserRepository;
import com.fleetflow.identity.internal.Base32;
import com.fleetflow.identity.internal.MfaRecoveryCode;
import com.fleetflow.identity.internal.MfaRecoveryCodeRepository;
import com.fleetflow.identity.internal.SecretCipher;
import com.fleetflow.identity.internal.Totp;
import com.fleetflow.shared.db.AccountScope;
import com.fleetflow.shared.ratelimit.RateLimiter;
import com.fleetflow.shared.security.Sha256;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Verificação em duas etapas por TOTP (RF-03).
 *
 * <ul>
 *   <li><b>Configurar:</b> {@link #beginEnrollment} cria um segredo PENDENTE (cifrado). Só vira MFA
 *       ativo em {@link #confirmEnrollment}, quando a pessoa digita um código válido, provando que
 *       o aplicativo está configurado. Nesse momento nascem os códigos de recuperação.
 *   <li><b>Entrar:</b> {@link #verify} aceita o código de 6 dígitos OU um código de recuperação.
 *   <li><b>Bloqueio (US-02):</b> após {@code fleetflow.mfa.max-failures} códigos errados seguidos,
 *       nada é aceito por 15 minutos (nem o código certo). Vale por usuário.
 *   <li><b>Sem reuso:</b> um código já aceito não vale de novo (o intervalo de 30 s é gravado de
 *       forma atômica no banco).
 * </ul>
 */
@Service
public class MfaService {

  private static final Logger log = LoggerFactory.getLogger(MfaService.class);

  private static final String ISSUER = "FleetFlow";
  private static final Duration LOCK_WINDOW = Duration.ofMinutes(15);
  private static final int RECOVERY_CODE_COUNT = 10;
  private static final SecureRandom RANDOM = new SecureRandom();

  /** O segredo (para digitar à mão) e o endereço otpauth (para o QR code). */
  public record Enrollment(String secret, String otpauthUri) {}

  private final AccountScope scope;
  private final AppUserRepository users;
  private final MfaRecoveryCodeRepository recoveryCodes;
  private final SecretCipher cipher;
  private final RateLimiter limiter;
  private final int maxFailures;

  public MfaService(
      AccountScope scope,
      AppUserRepository users,
      MfaRecoveryCodeRepository recoveryCodes,
      SecretCipher cipher,
      RateLimiter limiter,
      @Value("${fleetflow.mfa.max-failures:5}") int maxFailures,
      @Value("${fleetflow.mfa.enforce-for-managers:true}") boolean enforceForManagers) {
    this.scope = scope;
    this.users = users;
    this.recoveryCodes = recoveryCodes;
    this.cipher = cipher;
    this.limiter = limiter;
    this.maxFailures = maxFailures;
    if (!enforceForManagers) {
      log.warn("MFA obrigatório DESLIGADO (fleetflow.mfa.enforce-for-managers=false). Só em dev!");
    }
  }

  public boolean isEnabled(UUID accountId, UUID userId) {
    return scope.call(
        accountId, () -> users.findById(userId).map(AppUser::isMfaEnabled).orElse(false));
  }

  /** Quantos códigos de recuperação ainda não foram usados. */
  public long unusedRecoveryCodes(UUID accountId, UUID userId) {
    return scope.call(accountId, () -> recoveryCodes.countUnused(userId));
  }

  /**
   * Começa (ou retoma) a configuração. Chamar de novo devolve o MESMO segredo pendente, para
   * atualizar a página não invalidar o que a pessoa já escaneou.
   *
   * @param label como a conta aparece no aplicativo (e-mail ou usuário@empresa)
   */
  public Enrollment beginEnrollment(UUID accountId, UUID userId, String label) {
    String secret =
        scope.call(
            accountId,
            () -> {
              AppUser user = users.findById(userId).orElseThrow();
              if (user.isMfaEnabled()) {
                throw new IllegalStateException("A verificação em duas etapas já está ativa");
              }
              if (user.getMfaSecretEnc() == null) {
                String created = Base32.encode(Totp.newSecret());
                user.setMfaPendingSecret(cipher.encrypt(created, userId));
                return created;
              }
              return cipher.decrypt(user.getMfaSecretEnc(), userId);
            });
    return new Enrollment(secret, Totp.otpauthUri(ISSUER, label, secret));
  }

  /**
   * Conclui a configuração se o código estiver certo e devolve os códigos de recuperação EM CLARO.
   * É a única vez em que eles existem assim: no banco ficam só os hashes.
   *
   * @throws InvalidMfaCodeException código errado
   * @throws MfaLockedException erros demais seguidos
   */
  public List<String> confirmEnrollment(UUID accountId, UUID userId, String code) {
    assertNotLocked(userId);
    String normalized = code == null ? "" : code.replaceAll("\\s", "");

    Optional<List<String>> codes =
        scope.call(
            accountId,
            () -> {
              AppUser user = users.findById(userId).orElseThrow();
              if (user.isMfaEnabled() || user.getMfaSecretEnc() == null) {
                return Optional.empty();
              }
              String secret = cipher.decrypt(user.getMfaSecretEnc(), userId);
              OptionalLong step = Totp.matchingStep(secret, normalized, System.currentTimeMillis());
              if (step.isEmpty()) {
                return Optional.empty();
              }
              user.enableMfa(Instant.now(), step.getAsLong());
              return Optional.of(createRecoveryCodes(accountId, userId));
            });

    if (codes.isEmpty()) {
      limiter.recordFailure(bucket(userId), LOCK_WINDOW);
      throw new InvalidMfaCodeException();
    }
    limiter.reset(bucket(userId));
    return codes.get();
  }

  /**
   * Confere o código do login. Devolve false se estiver errado.
   *
   * @throws MfaLockedException se já houve erros demais (mesmo que este código estivesse certo)
   */
  public boolean verify(UUID accountId, UUID userId, String input) {
    assertNotLocked(userId);
    // Aceita "123 456" e "abcd-efgh-...": tiramos espaços e hífens e ignoramos maiúsculas.
    String normalized = input == null ? "" : input.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);

    boolean ok;
    if (normalized.matches("\\d{6}")) {
      ok = scope.call(accountId, () -> verifyTotp(userId, normalized));
    } else if (normalized.matches("[A-Z2-7]{16}")) {
      ok =
          scope.call(
              accountId,
              () -> recoveryCodes.consume(userId, Sha256.hex(normalized), Instant.now()) == 1);
    } else {
      ok = false;
    }

    if (ok) {
      limiter.reset(bucket(userId));
    } else {
      limiter.recordFailure(bucket(userId), LOCK_WINDOW);
    }
    return ok;
  }

  /** Remove o MFA e os códigos de recuperação (ex.: o usuário perdeu o celular). */
  void clear(UUID accountId, UUID userId) {
    scope.run(
        accountId,
        () -> {
          users.findById(userId).orElseThrow().clearMfa();
          recoveryCodes.deleteAllOf(userId);
        });
    limiter.reset(bucket(userId));
  }

  // ---------------------------------------------------------------------------------------------

  private boolean verifyTotp(UUID userId, String code) {
    AppUser user = users.findById(userId).orElse(null);
    if (user == null || !user.isMfaEnabled()) {
      return false;
    }
    String secret = cipher.decrypt(user.getMfaSecretEnc(), userId);
    OptionalLong step = Totp.matchingStep(secret, code, System.currentTimeMillis());
    // O UPDATE condicional é o que impede o reuso: se este intervalo (ou um mais novo) já foi
    // aceito, nenhuma linha muda e o código é recusado.
    return step.isPresent() && users.advanceMfaStep(userId, step.getAsLong()) == 1;
  }

  private List<String> createRecoveryCodes(UUID accountId, UUID userId) {
    recoveryCodes.deleteAllOf(userId);
    List<String> plain = new ArrayList<>();
    for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
      byte[] bytes = new byte[10]; // 80 bits = 16 caracteres Base32
      RANDOM.nextBytes(bytes);
      String code = Base32.encode(bytes);
      plain.add(code);
      recoveryCodes.save(new MfaRecoveryCode(accountId, userId, Sha256.hex(code)));
    }
    return plain;
  }

  private void assertNotLocked(UUID userId) {
    if (limiter.isBlocked(bucket(userId), maxFailures, LOCK_WINDOW)) {
      throw new MfaLockedException();
    }
  }

  private static String bucket(UUID userId) {
    return "mfa:user:" + userId;
  }
}
