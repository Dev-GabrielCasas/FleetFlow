package com.fleetflow.identity.internal.web;

import com.fleetflow.identity.AccessControl;
import com.fleetflow.identity.CurrentUser;
import com.fleetflow.identity.MfaService;
import com.fleetflow.identity.Permission;
import com.fleetflow.identity.Permissions;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Página inicial depois do login. Provisória: mostra quem está logado. Os módulos seguintes
 * (equipamentos, apontamentos...) vão pendurar suas telas em /app/**.
 */
@Controller
class HomeController {

  private final AccessControl accessControl;
  private final MfaService mfa;

  HomeController(AccessControl accessControl, MfaService mfa) {
    this.accessControl = accessControl;
    this.mfa = mfa;
  }

  @GetMapping("/app")
  String home(Model model) {
    // A rota já exige login (SecurityConfig); orElseThrow só protege contra configuração errada.
    CurrentUser user = accessControl.current().orElseThrow();
    model.addAttribute("roleKey", "role." + user.role().name());
    model.addAttribute(
        "canManageCompanies", Permissions.allows(user.role(), Permission.ACCOUNT_SETTINGS));
    model.addAttribute("canManageFleet", Permissions.allows(user.role(), Permission.FLEET_MANAGE));
    model.addAttribute(
        "canManageUsers", Permissions.allows(user.role(), Permission.USER_MANAGE));
    model.addAttribute("mfaEnabled", mfa.isEnabled(user.accountId(), user.userId()));
    return "home/index";
  }
}
