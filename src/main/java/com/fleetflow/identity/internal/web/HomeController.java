package com.fleetflow.identity.internal.web;

import com.fleetflow.identity.AccessControl;
import com.fleetflow.identity.CurrentUser;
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

  HomeController(AccessControl accessControl) {
    this.accessControl = accessControl;
  }

  @GetMapping("/app")
  String home(Model model) {
    // A rota já exige login (SecurityConfig); orElseThrow só protege contra configuração errada.
    CurrentUser user = accessControl.current().orElseThrow();
    model.addAttribute("roleKey", "role." + user.role().name());
    return "home/index";
  }
}
