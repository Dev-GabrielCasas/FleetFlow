package com.fleetflow.fleet.internal.web;

import com.fleetflow.fleet.CompanyService;
import com.fleetflow.fleet.EquipmentStatus;
import com.fleetflow.fleet.EquipmentType;
import com.fleetflow.fleet.FleetException;
import com.fleetflow.fleet.FleetService;
import com.fleetflow.fleet.MeterReading;
import com.fleetflow.fleet.MeterUnit;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Telas do inventário. Só HTTP: regras e permissão (FLEET_MANAGE) ficam no FleetService. */
@Controller
class EquipmentController {

  private static final String LIST = "redirect:/app/equipamentos";
  private static final String FORM = "fleet/equipment-form";

  private final FleetService fleet;
  private final CompanyService companies;

  EquipmentController(FleetService fleet, CompanyService companies) {
    this.fleet = fleet;
    this.companies = companies;
  }

  @GetMapping("/app/equipamentos")
  String list(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(required = false) EquipmentStatus status,
      @RequestParam(required = false) UUID unitId,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    model.addAttribute("result", fleet.listEquipment(q, status, unitId, page));
    model.addAttribute("q", q);
    model.addAttribute("status", status);
    model.addAttribute("unitId", unitId);
    model.addAttribute("companies", companies.list());
    model.addAttribute("statuses", EquipmentStatus.values());
    return "fleet/equipment-list";
  }

  @GetMapping("/app/equipamentos/novo")
  String newForm(Model model) {
    fleet.listEquipment("", null, 0); // só para barrar quem não tem permissão
    return form(model, "/app/equipamentos", EquipmentForm.empty(), false);
  }

  @PostMapping("/app/equipamentos")
  String create(EquipmentFormParams p, RedirectAttributes flash, Model model) {
    EquipmentForm form = p.toForm();
    try {
      fleet.createEquipment(form.toData());
      flash.addFlashAttribute("okKey", "fleet.equipment.ok.created");
      return LIST;
    } catch (FleetException e) {
      return formError(model, "/app/equipamentos", form, false, e);
    }
  }

  @GetMapping("/app/equipamentos/{id}/editar")
  String editForm(@PathVariable UUID id, Model model, RedirectAttributes flash) {
    try {
      return form(model, "/app/equipamentos/" + id, EquipmentForm.from(fleet.getEquipment(id)), true);
    } catch (FleetException e) {
      flash.addFlashAttribute("errorKey", "fleet.error." + e.code());
      return LIST;
    }
  }

  @PostMapping("/app/equipamentos/{id}")
  String update(
      @PathVariable UUID id, EquipmentFormParams p, RedirectAttributes flash, Model model) {
    EquipmentForm form = p.toForm();
    try {
      fleet.updateEquipment(id, form.toData());
      flash.addFlashAttribute("okKey", "fleet.equipment.ok.updated");
      return LIST;
    } catch (FleetException e) {
      return formError(model, "/app/equipamentos/" + id, form, true, e);
    }
  }

  @PostMapping("/app/equipamentos/{id}/leitura")
  String updateReading(
      @PathVariable UUID id, @RequestParam String meterReading, RedirectAttributes flash) {
    try {
      fleet.updateMeterReading(id, MeterReading.parse(meterReading));
      flash.addFlashAttribute("okKey", "fleet.equipment.ok.reading");
    } catch (FleetException e) {
      flash.addFlashAttribute("errorKey", "fleet.error." + e.code());
    }
    return LIST;
  }

  @PostMapping("/app/equipamentos/{id}/desativar")
  String deactivate(@PathVariable UUID id, RedirectAttributes flash) {
    return toggle(id, false, "fleet.equipment.ok.deactivated", flash);
  }

  @PostMapping("/app/equipamentos/{id}/ativar")
  String activate(@PathVariable UUID id, RedirectAttributes flash) {
    return toggle(id, true, "fleet.equipment.ok.activated", flash);
  }

  private String toggle(UUID id, boolean active, String okKey, RedirectAttributes flash) {
    try {
      fleet.setEquipmentActive(id, active);
      flash.addFlashAttribute("okKey", okKey);
    } catch (FleetException e) {
      flash.addFlashAttribute("errorKey", "fleet.error." + e.code());
    }
    return LIST;
  }

  private String form(Model model, String action, EquipmentForm form, boolean editing) {
    model.addAttribute("form", form);
    model.addAttribute("action", action);
    model.addAttribute("editing", editing);
    model.addAttribute("types", EquipmentType.values());
    model.addAttribute("units", MeterUnit.values());
    model.addAttribute("companies", companies.list());
    return FORM;
  }

  private String formError(
      Model model, String action, EquipmentForm form, boolean editing, FleetException e) {
    model.addAttribute("errorKey", "fleet.error." + e.code());
    return form(model, action, form, editing);
  }

  /** Parâmetros do formulário (o Spring preenche pelo nome do campo). */
  public record EquipmentFormParams(
      String code,
      EquipmentType type,
      String brand,
      String model,
      String modelYear,
      String plate,
      String serialNumber,
      MeterUnit meterUnit,
      String meterReading,
      UUID unitId) {

    EquipmentForm toForm() {
      return new EquipmentForm(
          code, type, brand, model, modelYear, plate, serialNumber, meterUnit, meterReading, unitId);
    }
  }
}
