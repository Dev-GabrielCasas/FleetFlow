package com.fleetflow.fleet.internal.web;

import com.fleetflow.fleet.FleetException;
import com.fleetflow.fleet.FleetService;
import com.fleetflow.fleet.SiteSummary;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Telas de obras. Só HTTP: regras e permissão (FLEET_MANAGE) ficam no FleetService. */
@Controller
class SiteController {

  private static final String LIST = "redirect:/app/obras";
  private static final String FORM = "fleet/site-form";

  private final FleetService fleet;

  SiteController(FleetService fleet) {
    this.fleet = fleet;
  }

  @GetMapping("/app/obras")
  String list(Model model) {
    model.addAttribute("items", fleet.listSites());
    return "fleet/site-list";
  }

  @GetMapping("/app/obras/nova")
  String newForm(Model model) {
    fleet.listSites(); // barra quem não tem permissão antes de mostrar o formulário
    model.addAttribute("action", "/app/obras");
    return FORM;
  }

  @PostMapping("/app/obras")
  String create(@RequestParam String name, RedirectAttributes flash, Model model) {
    try {
      fleet.createSite(name);
      flash.addFlashAttribute("okKey", "fleet.site.ok.created");
      return LIST;
    } catch (FleetException e) {
      return formError(model, "/app/obras", e, name, false);
    }
  }

  @GetMapping("/app/obras/{id}/editar")
  String editForm(@PathVariable UUID id, Model model, RedirectAttributes flash) {
    try {
      SiteSummary site = fleet.getSite(id);
      model.addAttribute("action", "/app/obras/" + id);
      model.addAttribute("name", site.name());
      model.addAttribute("editing", true);
      return FORM;
    } catch (FleetException e) {
      flash.addFlashAttribute("errorKey", "fleet.error." + e.code());
      return LIST;
    }
  }

  @PostMapping("/app/obras/{id}")
  String rename(
      @PathVariable UUID id, @RequestParam String name, RedirectAttributes flash, Model model) {
    try {
      fleet.renameSite(id, name);
      flash.addFlashAttribute("okKey", "fleet.site.ok.updated");
      return LIST;
    } catch (FleetException e) {
      return formError(model, "/app/obras/" + id, e, name, true);
    }
  }

  @PostMapping("/app/obras/{id}/desativar")
  String deactivate(@PathVariable UUID id, RedirectAttributes flash) {
    return toggle(id, false, "fleet.site.ok.deactivated", flash);
  }

  @PostMapping("/app/obras/{id}/ativar")
  String activate(@PathVariable UUID id, RedirectAttributes flash) {
    return toggle(id, true, "fleet.site.ok.activated", flash);
  }

  private String toggle(UUID id, boolean active, String okKey, RedirectAttributes flash) {
    try {
      fleet.setSiteActive(id, active);
      flash.addFlashAttribute("okKey", okKey);
    } catch (FleetException e) {
      flash.addFlashAttribute("errorKey", "fleet.error." + e.code());
    }
    return LIST;
  }

  private static String formError(
      Model model, String action, FleetException e, String name, boolean editing) {
    model.addAttribute("errorKey", "fleet.error." + e.code());
    model.addAttribute("action", action);
    model.addAttribute("name", name);
    model.addAttribute("editing", editing);
    return FORM;
  }
}
