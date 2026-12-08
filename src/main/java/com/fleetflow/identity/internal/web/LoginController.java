package com.fleetflow.identity.internal.web;

import com.fleetflow.identity.AccessControl;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Tela de entrada. O POST /login é tratado pelo Spring Security (ver SecurityConfig); aqui só
 * mostramos o formulário e a mensagem certa. O código do erro vem pela URL, então NUNCA o usamos
 * direto como chave de mensagem: só aceitamos os valores conhecidos abaixo.
 */
@Controller
class LoginController {

  private static final Map<String, String> ERRORS =
      Map.of(
          "invalid", "login.error.invalid",
          "locked", "login.error.locked",
          "unconfirmed", "login.error.unconfirmed");

  private final AccessControl accessControl;

  LoginController(AccessControl accessControl) {
    this.accessControl = accessControl;
  }

  @GetMapping("/login")
  String login(
      @RequestParam(required = false) String error,
      @RequestParam(required = false) String logout,
      @RequestParam(required = false) String changed,
      Model model) {
    if (accessControl.current().isPresent()) {
      return "redirect:/app";
    }
    if (error != null) {
      model.addAttribute("errorKey", ERRORS.getOrDefault(error, "login.error.invalid"));
    }
    model.addAttribute("loggedOut", logout != null);
    model.addAttribute("passwordChanged", changed != null);
    return "auth/login";
  }
}
