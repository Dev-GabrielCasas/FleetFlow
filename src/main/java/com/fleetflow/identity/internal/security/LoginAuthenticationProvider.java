package com.fleetflow.identity.internal.security;

import com.fleetflow.identity.IdentityService;
import com.fleetflow.identity.LoginCandidate;
import com.fleetflow.identity.MfaService;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.internal.PasswordPolicy;
import com.fleetflow.shared.ratelimit.RateLimiter;
import com.fleetflow.shared.security.Sha256;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

/**
 * Decide se um login é válido. Escrevemos o provider em vez de usar o DaoAuthenticationProvider
 * porque precisamos de três coisas que ele não faz: buscar o usuário SEM contexto de conta (RLS),
 * limitar tentativas por login e por IP, e gastar o mesmo tempo para login inexistente e senha
 * errada. A criptografia continua sendo a do Spring (Argon2id); aqui só orquestramos.
 *
 * <p>Mensagens: "login ou senha inválidos" é igual para login inexistente, senha errada e conta
 * desativada (não revelamos quais logins existem). Só quem ACERTOU a senha ouve algo mais
 * específico (e-mail não confirmado).
 */
@Component
public class LoginAuthenticationProvider implements AuthenticationProvider {

  private static final Logger log = LoggerFactory.getLogger(LoginAuthenticationProvider.class);
  private static final int MAX_LOGIN_LENGTH = 254;

  private final IdentityService identity;
  private final RateLimiter limiter;
  private final MfaService mfa;
  private final boolean enforceMfaForManagers;
  private final int maxFailuresPerUser;
  private final int maxFailuresPerIp;
  private final Duration window;

  public LoginAuthenticationProvider(
      IdentityService identity,
      RateLimiter limiter,
      MfaService mfa,
      @Value("${fleetflow.mfa.enforce-for-managers:true}") boolean enforceMfaForManagers,
      @Value("${fleetflow.login.max-failures-per-user:5}") int maxFailuresPerUser,
      @Value("${fleetflow.login.max-failures-per-ip:20}") int maxFailuresPerIp,
      @Value("${fleetflow.login.window-minutes:15}") long windowMinutes) {
    this.identity = identity;
    this.limiter = limiter;
    this.mfa = mfa;
    this.enforceMfaForManagers = enforceMfaForManagers;
    this.maxFailuresPerUser = maxFailuresPerUser;
    this.maxFailuresPerIp = maxFailuresPerIp;
    this.window = Duration.ofMinutes(windowMinutes);
  }

  @Override
  public Authentication authenticate(Authentication authentication) throws AuthenticationException {
    String login = authentication.getName() == null ? "" : authentication.getName().trim().toLowerCase(Locale.ROOT);
    String password = authentication.getCredentials() == null ? "" : authentication.getCredentials().toString();

    // O bucket usa o hash do que foi DIGITADO (existindo ou não): o bloqueio é igual para qualquer
    // login, então ele também não revela quais existem. O hash evita guardar e-mails no limitador.
    String userBucket = "login:user:" + Sha256.hex(login);
    String ipBucket = "login:ip:" + ipOf(authentication);

    // Bloqueado = nem confere a senha (e acertar a senha durante o bloqueio não adianta).
    if (limiter.isBlocked(userBucket, maxFailuresPerUser, window)
        || limiter.isBlocked(ipBucket, maxFailuresPerIp, window)) {
      log.warn("Login bloqueado por excesso de falhas (bucket de IP {})", ipOf(authentication));
      throw new LockedException("Muitas tentativas");
    }

    // Entradas absurdamente grandes nem chegam ao hash (evita custo de CPU de graça).
    boolean plausible = !login.isEmpty() && login.length() <= MAX_LOGIN_LENGTH && password.length() <= PasswordPolicy.MAX_LENGTH;
    Optional<LoginCandidate> match = plausible ? identity.authenticate(login, password) : Optional.empty();

    if (match.isEmpty()) {
      limiter.recordFailure(userBucket, window);
      limiter.recordFailure(ipBucket, window);
      throw new BadCredentialsException("Login ou senha inválidos");
    }

    LoginCandidate user = match.get();
    if (!user.active()) {
      // Mesma resposta de "senha errada": não confirmamos que a conta existe.
      throw new BadCredentialsException("Login ou senha inválidos");
    }
    if (!user.confirmed()) {
      throw new DisabledException("E-mail não confirmado");
    }

    limiter.reset(userBucket); // acertou: zera as falhas desse login (as do IP seguem até a janela acabar)
    // Senha certa. Agora o segundo fator: quem já tem MFA precisa digitar o código; admin e
    // gestor SEM MFA são obrigados a configurar (RF-03). Operador só usa se ativar por vontade.
    boolean hasMfa = mfa.isEnabled(user.accountId(), user.userId());
    boolean mustSetUpMfa = !hasMfa && enforceMfaForManagers && user.role() != Role.OPERATOR;
    AuthenticatedUser principal =
        new AuthenticatedUser(
            user.userId(),
            user.accountId(),
            user.role(),
            login,
            user.mustChangePassword(),
            hasMfa,
            mustSetUpMfa);
    UsernamePasswordAuthenticationToken result =
        UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
    result.setDetails(authentication.getDetails());
    return result;
  }

  @Override
  public boolean supports(Class<?> authentication) {
    return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
  }

  /**
   * IP de quem chamou. ATENÇÃO: atrás de proxy reverso este é o IP do proxy; o tratamento de
   * X-Forwarded-For (só de proxy confiável) fica para a fase de deploy.
   */
  private static String ipOf(Authentication authentication) {
    if (authentication.getDetails() instanceof WebAuthenticationDetails details
        && details.getRemoteAddress() != null) {
      return details.getRemoteAddress();
    }
    return "unknown";
  }
}
