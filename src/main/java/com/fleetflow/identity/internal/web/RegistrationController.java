package com.fleetflow.identity.internal.web;

import com.fleetflow.identity.RegistrationService;
import com.fleetflow.identity.RegistrationService.ConfirmedAccount;
import com.fleetflow.identity.RegistrationService.Outcome;
import com.fleetflow.identity.RegistrationValidationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Objects;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Telas públicas de cadastro. O controller só cuida de HTTP: lê o formulário, chama o serviço e
 * escolhe a tela. As regras ficam no RegistrationService (ADR-004).
 */
@Controller
class RegistrationController {

  private static final String FORM_VIEW = "registration/form";

  private final RegistrationService registration;

  RegistrationController(RegistrationService registration) {
    this.registration = registration;
  }

  @GetMapping("/")
  String home() {
    // Quem já está logado vai para o sistema; quem não está é levado ao /login pelo Spring Security.
    return "redirect:/app";
  }

  @GetMapping("/cadastro")
  String form(Model model) {
    model.addAttribute("form", new RegistrationForm());
    return FORM_VIEW;
  }

  @PostMapping("/cadastro")
  String submit(
      @ModelAttribute("form") RegistrationForm form,
      BindingResult errors,
      HttpServletRequest request,
      HttpServletResponse response) {

    if (!Objects.equals(form.getPassword(), form.getPasswordConfirm())) {
      errors.rejectValue(
          "passwordConfirm", "registration.password.mismatch", "As senhas não são iguais.");
    }
    if (errors.hasErrors()) {
      return FORM_VIEW;
    }

    try {
      Outcome outcome =
          registration.register(
              new RegistrationService.Command(
                  form.getCompanyName(),
                  form.getAdminName(),
                  form.getEmail(),
                  form.getPassword(),
                  form.isAcceptTerms(),
                  request.getRemoteAddr()));
      if (outcome == Outcome.RATE_LIMITED) {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", "3600");
        return "registration/too-many";
      }
      // POST/Redirect/GET: atualizar a página não reenvia o formulário.
      return "redirect:/cadastro/enviado";
    } catch (RegistrationValidationException e) {
      e.problems().forEach(p -> errors.rejectValue(p.field(), p.code(), p.message()));
      return FORM_VIEW;
    }
  }

  @GetMapping("/cadastro/enviado")
  String submitted() {
    return "registration/submitted";
  }

  /**
   * O link do e-mail abre esta página, que só MOSTRA um botão. Quem consome o token é o POST.
   * Assim, antivírus e pré-visualizadores de link, que fazem GET sozinhos, não gastam o token.
   */
  @GetMapping("/cadastro/confirmar")
  String confirmPage(@RequestParam(name = "token", required = false) String token, Model model) {
    model.addAttribute("token", token);
    return "registration/confirm";
  }

  @PostMapping("/cadastro/confirmar")
  String confirm(
      @RequestParam(name = "token", required = false) String token,
      Model model,
      HttpServletResponse response) {
    Optional<ConfirmedAccount> confirmed = registration.confirmEmail(token);
    if (confirmed.isEmpty()) {
      response.setStatus(HttpStatus.BAD_REQUEST.value());
      return "registration/invalid-token";
    }
    model.addAttribute("companyName", confirmed.get().companyName());
    model.addAttribute("slug", confirmed.get().slug());
    return "registration/confirmed";
  }
}
