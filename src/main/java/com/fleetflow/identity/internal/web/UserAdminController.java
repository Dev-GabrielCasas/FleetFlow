package com.fleetflow.identity.internal.web;

import com.fleetflow.accounts.AccountService;
import com.fleetflow.identity.AccessControl;
import com.fleetflow.identity.CreatedOperator;
import com.fleetflow.identity.CurrentUser;
import com.fleetflow.identity.Permission;
import com.fleetflow.identity.UserAdminService;
import com.fleetflow.identity.UserManagementException;
import com.fleetflow.identity.UsernameAlreadyUsedException;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Telas do administrador para gerir a equipe. Aqui só há HTTP: as regras e a checagem de
 * permissão (USER_MANAGE) ficam no {@link UserAdminService}.
 */
@Controller
class UserAdminController {

  private static final String LIST = "redirect:/app/usuarios";

  private final UserAdminService admin;
  private final AccessControl accessControl;
  private final AccountService accounts;

  UserAdminController(UserAdminService admin, AccessControl accessControl, AccountService accounts) {
    this.admin = admin;
    this.accessControl = accessControl;
    this.accounts = accounts;
  }

  @GetMapping("/app/usuarios")
  String list(Model model) {
    model.addAttribute("rows", admin.list());
    model.addAttribute("selfId", accessControl.current().orElseThrow().userId());
    return "users/list";
  }

  @GetMapping("/app/usuarios/novo")
  String newOperatorForm() {
    // A permissão é do serviço, mas barramos aqui também para o operador nem ver o formulário.
    accessControl.requirePermission(Permission.USER_MANAGE);
    return "users/new";
  }

  @PostMapping("/app/usuarios/operadores")
  String createOperator(
      @RequestParam String username, @RequestParam String fullName, Model model) {
    try {
      CreatedOperator created = admin.createOperator(username, fullName);
      CurrentUser caller = accessControl.current().orElseThrow();
      String slug = accounts.findById(caller.accountId(), caller.accountId()).orElseThrow().slug();
      model.addAttribute("name", created.user().fullName());
      model.addAttribute("login", created.user().username() + "@" + slug);
      model.addAttribute("password", created.temporaryPassword());
      model.addAttribute("titleKey", "users.created.heading");
      // Renderiza direto (sem redirect): a senha não pode ir para URL nem para a sessão.
      return "users/credentials";
    } catch (UsernameAlreadyUsedException e) {
      return formError(model, "users.error.usernametaken", username, fullName);
    } catch (UserManagementException e) {
      return formError(model, "users.error." + e.code(), username, fullName);
    } catch (IllegalArgumentException e) {
      // Usuário fora do formato permitido: a mensagem já é escrita para a pessoa.
      model.addAttribute("errorText", e.getMessage());
      model.addAttribute("username", username);
      model.addAttribute("fullName", fullName);
      return "users/new";
    }
  }

  @PostMapping("/app/usuarios/{id}/desativar")
  String deactivate(@PathVariable UUID id, RedirectAttributes flash) {
    return act(flash, "users.ok.deactivated", () -> admin.deactivate(id));
  }

  @PostMapping("/app/usuarios/{id}/ativar")
  String activate(@PathVariable UUID id, RedirectAttributes flash) {
    return act(flash, "users.ok.activated", () -> admin.activate(id));
  }

  @PostMapping("/app/usuarios/{id}/mfa/redefinir")
  String resetMfa(@PathVariable UUID id, RedirectAttributes flash) {
    return act(flash, "users.ok.mfareset", () -> admin.resetMfa(id));
  }

  @PostMapping("/app/usuarios/{id}/senha")
  String resetPassword(@PathVariable UUID id, RedirectAttributes flash, Model model) {
    try {
      String password = admin.resetOperatorPassword(id);
      CurrentUser caller = accessControl.current().orElseThrow();
      String slug = accounts.findById(caller.accountId(), caller.accountId()).orElseThrow().slug();
      var target =
          admin.list().stream().filter(m -> m.user().id().equals(id)).findFirst().orElseThrow();
      model.addAttribute("name", target.user().fullName());
      model.addAttribute("login", target.user().username() + "@" + slug);
      model.addAttribute("password", password);
      model.addAttribute("titleKey", "users.reset.heading");
      return "users/credentials";
    } catch (UserManagementException e) {
      flash.addFlashAttribute("errorKey", "users.error." + e.code());
      return LIST;
    }
  }

  // ---------------------------------------------------------------------------------------------

  private String act(RedirectAttributes flash, String okKey, Runnable action) {
    try {
      action.run();
      flash.addFlashAttribute("okKey", okKey);
    } catch (UserManagementException e) {
      flash.addFlashAttribute("errorKey", "users.error." + e.code());
    }
    return LIST;
  }

  private static String formError(Model model, String key, String username, String fullName) {
    model.addAttribute("errorKey", key);
    model.addAttribute("username", username);
    model.addAttribute("fullName", fullName);
    return "users/new";
  }
}
