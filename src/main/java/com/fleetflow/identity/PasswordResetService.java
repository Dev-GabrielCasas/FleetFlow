package com.fleetflow.identity;

import com.fleetflow.identity.internal.EmailAddresses;
import com.fleetflow.identity.internal.LoginLookup;
import com.fleetflow.identity.internal.PasswordPolicy;
import com.fleetflow.shared.email.EmailMessage;
import com.fleetflow.shared.email.EmailSender;
import com.fleetflow.shared.ratelimit.RateLimiter;
import com.fleetflow.shared.security.Sha256;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

/**
 * Recuperação de senha por link de uso único (RF-04, US-03).
 *
 * <ul>
 *   <li><b>Resposta uniforme:</b> quem pede vê sempre a mesma tela, o e-mail exista ou não. Só o
 *       dono do e-mail fica sabendo. (O envio acontece só quando o e-mail existe, então há uma
 *       pequena diferença de tempo; é um limite conhecido, como no cadastro.)
 *   <li><b>Link curto:</b> vale 30 minutos e uma única vez; pedir outro invalida o anterior.
 *   <li><b>Senha fraca não queima o link:</b> a política é validada antes de consumir o token.
 *   <li><b>Efeito colateral de segurança:</b> trocar a senha encerra TODAS as sessões do usuário e
 *       avisa por e-mail. O MFA continua exigido no próximo login: recuperar senha não o contorna.
 *   <li>Operadores não têm e-mail: o administrador redefine a senha deles.
 * </ul>
 */
@Service
public class PasswordResetService {

  private static final java.util.Locale PT_BR = Locale.forLanguageTag("pt-BR");
  private static final Duration TOKEN_VALIDITY = Duration.ofMinutes(30);
  private static final Duration WINDOW = Duration.ofHours(1);

  public enum Outcome {
    SUBMITTED,
    RATE_LIMITED
  }

  public enum Result {
    OK,
    INVALID_TOKEN
  }

  private final IdentityService identity;
  private final AuthTokenService tokens;
  private final LoginLookup loginLookup;
  private final RateLimiter limiter;
  private final EmailSender emailSender;
  private final MessageSource messages;
  private final SessionRevoker sessions;
  private final String baseUrl;
  private final int maxPerIp;
  private final int maxPerEmail;

  public PasswordResetService(
      IdentityService identity,
      AuthTokenService tokens,
      LoginLookup loginLookup,
      RateLimiter limiter,
      EmailSender emailSender,
      MessageSource messages,
      SessionRevoker sessions,
      @Value("${fleetflow.public-base-url}") String baseUrl,
      @Value("${fleetflow.reset.max-per-ip:5}") int maxPerIp,
      @Value("${fleetflow.reset.max-per-email:3}") int maxPerEmail) {
    this.identity = identity;
    this.tokens = tokens;
    this.loginLookup = loginLookup;
    this.limiter = limiter;
    this.emailSender = emailSender;
    this.messages = messages;
    this.sessions = sessions;
    this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    this.maxPerIp = maxPerIp;
    this.maxPerEmail = maxPerEmail;
  }

  /** Pede o link. A resposta é a mesma para e-mail existente, inexistente ou inválido. */
  public Outcome requestReset(String email, String clientIp) {
    String normalized = EmailAddresses.normalizeOrNull(email);
    if (normalized == null) {
      return Outcome.SUBMITTED; // formato inválido: mesma resposta, nada a enviar
    }
    String ip = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp;
    if (!limiter.tryAcquire("reset:ip:" + ip, maxPerIp, WINDOW)
        || !limiter.tryAcquire("reset:email:" + Sha256.hex(normalized), maxPerEmail, WINDOW)) {
      return Outcome.RATE_LIMITED;
    }

    loginLookup
        .byEmail(normalized)
        .filter(user -> user.active() && user.confirmed())
        .ifPresent(
            user -> {
              String token =
                  tokens.issue(
                      user.accountId(), user.userId(), TokenPurpose.PASSWORD_RESET, TOKEN_VALIDITY);
              String link =
                  baseUrl
                      + "/senha/redefinir?token="
                      + URLEncoder.encode(token, StandardCharsets.UTF_8);
              emailSender.send(
                  new EmailMessage(
                      normalized,
                      messages.getMessage("email.reset.subject", null, PT_BR),
                      messages.getMessage("email.reset.body", new Object[] {link}, PT_BR)));
            });
    return Outcome.SUBMITTED;
  }

  /** O link ainda vale? (Usado para decidir entre mostrar o formulário ou "link inválido".) */
  public boolean isTokenValid(String token) {
    return tokens.peek(token, TokenPurpose.PASSWORD_RESET).isPresent();
  }

  /**
   * Troca a senha usando o link.
   *
   * @throws WeakPasswordException se a nova senha não atender à política (o link continua válido)
   */
  public Result reset(String token, String newPassword) {
    Optional<TokenOwner> owner = tokens.peek(token, TokenPurpose.PASSWORD_RESET);
    if (owner.isEmpty()) {
      return Result.INVALID_TOKEN;
    }
    Optional<UserSummary> user = identity.findUser(owner.get().accountId(), owner.get().userId());
    if (user.isEmpty() || !user.get().active()) {
      return Result.INVALID_TOKEN;
    }

    // Valida ANTES de consumir: uma senha fraca não pode gastar o link.
    PasswordPolicy.validate(newPassword, user.get().email());

    // Consumir é atômico: se dois cliques chegarem juntos, só um passa.
    if (tokens.consume(token, TokenPurpose.PASSWORD_RESET).isEmpty()) {
      return Result.INVALID_TOKEN;
    }
    identity.setPassword(owner.get().accountId(), owner.get().userId(), newPassword);
    sessions.revokeAllOf(owner.get().userId());

    emailSender.send(
        new EmailMessage(
            user.get().email(),
            messages.getMessage("email.passwordchanged.subject", null, PT_BR),
            messages.getMessage("email.passwordchanged.body", new Object[] {baseUrl}, PT_BR)));
    return Result.OK;
  }
}
