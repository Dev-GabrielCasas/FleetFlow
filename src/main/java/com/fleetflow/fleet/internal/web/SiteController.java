package com.fleetflow.fleet.internal.web;

import com.fleetflow.fleet.FleetException;
import com.fleetflow.fleet.FleetService;
import com.fleetflow.fleet.SiteData;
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
  String list(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    model.addAttribute("result", fleet.listSites(q, page));
    model.addAttribute("q", q);
    return "fleet/site-list";
  }

  @GetMapping("/app/obras/nova")
  String newForm(Model model) {
    fleet.listSites("", 0); // barra quem não tem permissão antes de mostrar o formulário
    return form(model, "/app/obras", new SiteData("", "", ""), false);
  }

  @PostMapping("/app/obras")
  String create(
      @RequestParam String name,
      @RequestParam(defaultValue = "") String client,
      @RequestParam(defaultValue = "") String address,
      RedirectAttributes flash,
      Model model) {
    SiteData data = new SiteData(name, client, address);
    try {
      fleet.createSite(data);
      flash.addFlashAttribute("okKey", "fleet.site.ok.created");
      return LIST;
    } catch (FleetException e) {
      return formError(model, "/app/obras", data, false, e);
    }
  }

  @GetMapping("/app/obras/{id}/editar")
  String editForm(@PathVariable UUID id, Model model, RedirectAttributes flash) {
    try {
      var site = fleet.getSite(id);
      return form(
          model,
          "/app/obras/" + id,
          new SiteData(
              site.name(),
              site.client() == null ? "" : site.client(),
              site.address() == null ? "" : site.address()),
          true);
    } catch (FleetException e) {
      flash.addFlashAttribute("errorKey", "fleet.error." + e.code());
      return LIST;
    }
  }

  @PostMapping("/app/obras/{id}")
  String update(
      @PathVariable UUID id,
      @RequestParam String name,
      @RequestParam(defaultValue = "") String client,
      @RequestParam(defaultValue = "") String address,
      RedirectAttributes flash,
      Model model) {
    SiteData data = new SiteData(name, client, address);
    try {
      fleet.updateSite(id, data);
      flash.addFlashAttribute("okKey", "fleet.site.ok.updated");
      return LIST;
    } catch (FleetException e) {
      return formError(model, "/app/obras/" + id, data, true, e);
    }
  }

  @PostMapping("/app/obras/{id}/concluir")
  String complete(@PathVariable UUID id, RedirectAttributes flash) {
    return toggle(id, false, "fleet.site.ok.completed", flash);
  }

  @PostMapping("/app/obras/{id}/reabrir")
  String reopen(@PathVariable UUID id, RedirectAttributes flash) {
    return toggle(id, true, "fleet.site.ok.reopened", flash);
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

  private static String form(Model model, String action, SiteData data, boolean editing) {
    model.addAttribute("data", data);
    model.addAttribute("action", action);
    model.addAttribute("editing", editing);
    return FORM;
  }

  private static String formError(
      Model model, String action, SiteData data, boolean editing, FleetException e) {
    model.addAttribute("errorKey", "fleet.error." + e.code());
    return form(model, action, data, editing);
  }
}
