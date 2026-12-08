package com.fleetflow.identity.internal.web;

import com.fleetflow.identity.AccessControl;
import com.fleetflow.identity.CurrentUser;
import com.fleetflow.identity.IdentityService;
import com.fleetflow.identity.InvalidCurrentPasswordException;
import com.fleetflow.identity.SessionRevoker;
import com.fleetflow.identity.WeakPasswordException;
import com.fleetflow.shared.ratelimit.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Troca de senha do próprio usuário. É também a tela obrigatória do operador no primeiro acesso
 * (senha provisória). Depois de trocar, TODAS as sessões do usuário são encerradas e ele entra
 * de novo: se alguém tivesse a senha antiga, perde o acesso junto.
 */
@Controller
class PasswordController {

  private static final String VIEW = "account/password";
  private static final int MAX_ATTEMPTS = 5;
  private static final Duration WINDOW = Duration.ofMinutes(15);

  private final AccessControl accessControl;
  private final IdentityService identity;
  private final SessionRevoker sessions;
  private final RateLimiter limiter;

  PasswordController(
      AccessControl accessControl,
      IdentityService identity,
      SessionRevoker sessions,
      RateLimiter limiter) {
    this.accessControl = accessControl;
    this.identity = identity;
    this.sessions = sessions;
    this.limiter = limiter;
  }

  @GetMapping("/conta/senha")
  String form() {
    return VIEW;
  }

  @PostMapping("/conta/senha")
  String change(
      @RequestParam String currentPassword,
      @RequestParam String newPassword,
      @RequestParam String newPasswordConfirm,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model) {
    CurrentUser user = accessControl.current().orElseThrow();

    // Quem tem a sessão mas não a senha atual não pode ficar tentando para sempre.
    if (!limiter.tryAcquire("pwchange:user:" + user.userId(), MAX_ATTEMPTS, WINDOW)) {
      model.addAttribute("errorKey", "password.error.toomany");
      return VIEW;
    }
    if (!Objects.equals(newPassword, newPasswordConfirm)) {
      model.addAttribute("errorKey", "password.error.mismatch");
      return VIEW;
    }
    try {
      identity.changePassword(user.accountId(), user.userId(), currentPassword, newPassword);
    } catch (InvalidCurrentPasswordException e) {
      model.addAttribute("errorKey", "password.error.current");
      return VIEW;
    } catch (WeakPasswordException e) {
      // A mensagem da política é escrita para o usuário (ver PasswordPolicy).
      model.addAttribute("errorText", e.getMessage());
      return VIEW;
    }

    limiter.reset("pwchange:user:" + user.userId());
    sessions.revokeAllOf(user.userId());
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    new SecurityContextLogoutHandler().logout(request, response, authentication);
    return "redirect:/login?changed";
  }
}
