package com.fleetflow.identity.internal.web;

import com.fleetflow.identity.PasswordResetService;
import com.fleetflow.identity.PasswordResetService.Outcome;
import com.fleetflow.identity.PasswordResetService.Result;
import com.fleetflow.identity.WeakPasswordException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Telas públicas de "esqueci minha senha". As regras ficam no PasswordResetService. */
@Controller
class PasswordResetController {

  private final PasswordResetService reset;

  PasswordResetController(PasswordResetService reset) {
    this.reset = reset;
  }

  @GetMapping("/senha/esqueci")
  String forgotForm() {
    return "password/forgot";
  }

  @PostMapping("/senha/esqueci")
  String forgot(
      @RequestParam(name = "email", required = false) String email,
      HttpServletRequest request,
      HttpServletResponse response) {
    if (reset.requestReset(email, request.getRemoteAddr()) == Outcome.RATE_LIMITED) {
      response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
      response.setHeader("Retry-After", "3600");
      return "password/too-many";
    }
    // POST/Redirect/GET e a MESMA tela para e-mail existente ou não.
    return "redirect:/senha/esqueci/enviado";
  }

  @GetMapping("/senha/esqueci/enviado")
  String sent() {
    return "password/sent";
  }

  /** Abre o formulário se o link ainda vale. Não consome nada: quem consome é o POST. */
  @GetMapping("/senha/redefinir")
  String resetForm(
      @RequestParam(name = "token", required = false) String token,
      Model model,
      HttpServletResponse response) {
    if (!reset.isTokenValid(token)) {
      response.setStatus(HttpStatus.BAD_REQUEST.value());
      return "password/invalid-token";
    }
    model.addAttribute("token", token);
    return "password/reset";
  }

  @PostMapping("/senha/redefinir")
  String doReset(
      @RequestParam(name = "token", required = false) String token,
      @RequestParam(name = "newPassword", required = false) String newPassword,
      @RequestParam(name = "newPasswordConfirm", required = false) String confirm,
      Model model,
      HttpServletResponse response) {
    model.addAttribute("token", token);
    if (!Objects.equals(newPassword, confirm)) {
      model.addAttribute("errorKey", "password.error.mismatch");
      return "password/reset";
    }
    try {
      Result result = reset.reset(token, newPassword);
      if (result == Result.INVALID_TOKEN) {
        response.setStatus(HttpStatus.BAD_REQUEST.value());
        return "password/invalid-token";
      }
    } catch (WeakPasswordException e) {
      model.addAttribute("errorText", e.getMessage());
      return "password/reset";
    }
    return "redirect:/login?changed";
  }
}
