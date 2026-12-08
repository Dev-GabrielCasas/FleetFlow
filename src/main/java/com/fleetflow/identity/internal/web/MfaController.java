package com.fleetflow.identity.internal.web;

import com.fleetflow.identity.InvalidMfaCodeException;
import com.fleetflow.identity.MfaLockedException;
import com.fleetflow.identity.MfaService;
import com.fleetflow.identity.MfaService.Enrollment;
import com.fleetflow.identity.internal.QrCodes;
import com.fleetflow.identity.internal.security.AuthenticatedUser;
import com.fleetflow.identity.internal.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Telas da verificação em duas etapas: o código no login e a configuração do aplicativo. O acesso
 * "pela metade" é controlado pelo MfaGateFilter; aqui só tratamos HTTP.
 */
@Controller
class MfaController {

  private static final String LOGIN_VIEW = "auth/mfa";
  private static final String SETUP_VIEW = "account/mfa-setup";

  private final MfaService mfa;

  MfaController(MfaService mfa) {
    this.mfa = mfa;
  }

  // ---- código no login -----------------------------------------------------------------------

  @GetMapping("/login/mfa")
  String codeForm() {
    AuthenticatedUser user = SessionUser.current().orElseThrow();
    return user.mfaPending() ? LOGIN_VIEW : "redirect:/app";
  }

  @PostMapping("/login/mfa")
  String verifyCode(
      @RequestParam(name = "code", required = false) String code,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model) {
    AuthenticatedUser user = SessionUser.current().orElseThrow();
    if (!user.mfaPending()) {
      return "redirect:/app";
    }
    try {
      if (!mfa.verify(user.accountId(), user.userId(), code)) {
        model.addAttribute("errorKey", "mfa.error.invalid");
        return LOGIN_VIEW;
      }
    } catch (MfaLockedException e) {
      model.addAttribute("errorKey", "mfa.error.locked");
      return LOGIN_VIEW;
    }
    SessionUser.replace(request, response, user.withMfaVerified());
    return "redirect:/app";
  }

  // ---- configuração --------------------------------------------------------------------------

  @GetMapping("/conta/mfa/configurar")
  String setupForm(Model model) {
    AuthenticatedUser user = SessionUser.current().orElseThrow();
    if (mfa.isEnabled(user.accountId(), user.userId())) {
      return "redirect:/app";
    }
    return renderSetup(model, user, null);
  }

  @PostMapping("/conta/mfa/configurar")
  String confirmSetup(
      @RequestParam(name = "code", required = false) String code,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model) {
    AuthenticatedUser user = SessionUser.current().orElseThrow();
    if (mfa.isEnabled(user.accountId(), user.userId())) {
      return "redirect:/app";
    }
    try {
      List<String> codes = mfa.confirmEnrollment(user.accountId(), user.userId(), code);
      SessionUser.replace(request, response, user.withMfaEnabled());
      // Sem redirect de propósito: os códigos aparecem só nesta resposta e não ficam em URL/histórico.
      model.addAttribute("codes", codes.stream().map(MfaController::group).toList());
      return "account/mfa-codes";
    } catch (InvalidMfaCodeException e) {
      return renderSetup(model, user, "mfa.error.invalid");
    } catch (MfaLockedException e) {
      return renderSetup(model, user, "mfa.error.locked");
    }
  }

  private String renderSetup(Model model, AuthenticatedUser user, String errorKey) {
    Enrollment enrollment = mfa.beginEnrollment(user.accountId(), user.userId(), user.login());
    model.addAttribute("qr", QrCodes.pngDataUri(enrollment.otpauthUri()));
    model.addAttribute("otpauthUri", enrollment.otpauthUri());
    model.addAttribute("secret", group(enrollment.secret()));
    model.addAttribute("required", user.mfaSetupRequired());
    if (errorKey != null) {
      model.addAttribute("errorKey", errorKey);
    }
    return SETUP_VIEW;
  }

  /** ABCDEFGHIJKLMNOP -> "ABCD EFGH IJKL MNOP" (mais fácil de ler e de digitar). */
  private static String group(String value) {
    return value.replaceAll("(.{4})(?!$)", "$1 ");
  }
}
