package com.fleetflow.fleet.internal.web;

import com.fleetflow.accounts.Cnpj;
import com.fleetflow.accounts.UnitException;
import com.fleetflow.accounts.UnitSummary;
import com.fleetflow.fleet.CompanyService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Telas das empresas do grupo. Só HTTP: regras e permissão (ACCOUNT_SETTINGS) ficam no serviço. */
@Controller
class CompanyController {

  private static final String LIST = "redirect:/app/empresas";
  private static final String FORM = "fleet/company-form";

  /** Linha da lista, com o CNPJ já formatado para exibição. */
  public record CompanyRow(UUID id, String name, String cnpj) {}

  private final CompanyService companies;

  CompanyController(CompanyService companies) {
    this.companies = companies;
  }

  @GetMapping("/app/empresas")
  String list(Model model) {
    List<CompanyRow> rows =
        companies.list().stream()
            .map(u -> new CompanyRow(u.id(), u.name(), Cnpj.format(u.cnpj())))
            .toList();
    model.addAttribute("rows", rows);
    return "fleet/company-list";
  }

  @GetMapping("/app/empresas/nova")
  String newForm(Model model) {
    companies.requireCanManage();
    return form(model, "/app/empresas", "", "", false);
  }

  @PostMapping("/app/empresas")
  String create(
      @RequestParam String name,
      @RequestParam(defaultValue = "") String cnpj,
      RedirectAttributes flash,
      Model model) {
    try {
      companies.create(name, cnpj);
      flash.addFlashAttribute("okKey", "company.ok.created");
      return LIST;
    } catch (UnitException e) {
      return formError(model, "/app/empresas", name, cnpj, false, e);
    }
  }

  @GetMapping("/app/empresas/{id}/editar")
  String editForm(@PathVariable UUID id, Model model, RedirectAttributes flash) {
    try {
      UnitSummary unit = companies.get(id);
      return form(model, "/app/empresas/" + id, unit.name(), Cnpj.format(unit.cnpj()), true);
    } catch (UnitException e) {
      flash.addFlashAttribute("errorKey", "company.error." + e.code());
      return LIST;
    }
  }

  @PostMapping("/app/empresas/{id}")
  String update(
      @PathVariable UUID id,
      @RequestParam String name,
      @RequestParam(defaultValue = "") String cnpj,
      RedirectAttributes flash,
      Model model) {
    try {
      companies.update(id, name, cnpj);
      flash.addFlashAttribute("okKey", "company.ok.updated");
      return LIST;
    } catch (UnitException e) {
      return formError(model, "/app/empresas/" + id, name, cnpj, true, e);
    }
  }

  private static String form(Model model, String action, String name, String cnpj, boolean editing) {
    model.addAttribute("action", action);
    model.addAttribute("name", name);
    model.addAttribute("cnpj", cnpj);
    model.addAttribute("editing", editing);
    return FORM;
  }

  private static String formError(
      Model model, String action, String name, String cnpj, boolean editing, UnitException e) {
    model.addAttribute("errorKey", "company.error." + e.code());
    return form(model, action, name, cnpj, editing);
  }
}
