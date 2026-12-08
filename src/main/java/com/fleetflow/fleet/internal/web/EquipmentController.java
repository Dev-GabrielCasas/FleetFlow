package com.fleetflow.fleet.internal.web;

import com.fleetflow.fleet.EquipmentSummary;
import com.fleetflow.fleet.EquipmentType;
import com.fleetflow.fleet.FleetException;
import com.fleetflow.fleet.FleetService;
import com.fleetflow.fleet.HourMeter;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Telas de equipamentos. Só HTTP: regras e permissão (FLEET_MANAGE) ficam no FleetService. */
@Controller
class EquipmentController {

  private static final String LIST = "redirect:/app/equipamentos";
  private static final String FORM = "fleet/equipment-form";

  private final FleetService fleet;

  EquipmentController(FleetService fleet) {
    this.fleet = fleet;
  }

  @GetMapping("/app/equipamentos")
  String list(Model model) {
    model.addAttribute("items", fleet.listEquipment());
    return "fleet/equipment-list";
  }

  @GetMapping("/app/equipamentos/novo")
  String newForm(Model model) {
    fleet.listEquipment(); // só para barrar quem não tem permissão antes de mostrar o formulário
    model.addAttribute("types", EquipmentType.values());
    model.addAttribute("action", "/app/equipamentos");
    model.addAttribute("hourMeter", "0");
    return FORM;
  }

  @PostMapping("/app/equipamentos")
  String create(
      @RequestParam String code,
      @RequestParam(required = false) EquipmentType type,
      @RequestParam(required = false) String model,
      @RequestParam String hourMeter,
      RedirectAttributes flash,
      Model view) {
    try {
      fleet.createEquipment(code, type, model, HourMeter.parse(hourMeter));
      flash.addFlashAttribute("okKey", "fleet.equipment.ok.created");
      return LIST;
    } catch (FleetException e) {
      return formError(view, "/app/equipamentos", e, code, type, model, hourMeter);
    }
  }

  @GetMapping("/app/equipamentos/{id}/editar")
  String editForm(@PathVariable UUID id, Model model, RedirectAttributes flash) {
    try {
      EquipmentSummary e = fleet.getEquipment(id);
      model.addAttribute("types", EquipmentType.values());
      model.addAttribute("action", "/app/equipamentos/" + id);
      model.addAttribute("code", e.code());
      model.addAttribute("type", e.type());
      model.addAttribute("model", e.model());
      model.addAttribute("hourMeter", e.hourMeter().toPlainString());
      model.addAttribute("editing", true);
      return FORM;
    } catch (FleetException e) {
      flash.addFlashAttribute("errorKey", "fleet.error." + e.code());
      return LIST;
    }
  }

  @PostMapping("/app/equipamentos/{id}")
  String update(
      @PathVariable UUID id,
      @RequestParam String code,
      @RequestParam(required = false) EquipmentType type,
      @RequestParam(required = false) String model,
      @RequestParam String hourMeter,
      RedirectAttributes flash,
      Model view) {
    try {
      fleet.updateEquipment(id, code, type, model, HourMeter.parse(hourMeter));
      flash.addFlashAttribute("okKey", "fleet.equipment.ok.updated");
      return LIST;
    } catch (FleetException e) {
      view.addAttribute("editing", true);
      return formError(view, "/app/equipamentos/" + id, e, code, type, model, hourMeter);
    }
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

  private static String formError(
      Model model,
      String action,
      FleetException e,
      String code,
      EquipmentType type,
      String modelText,
      String hourMeter) {
    model.addAttribute("errorKey", "fleet.error." + e.code());
    model.addAttribute("types", EquipmentType.values());
    model.addAttribute("action", action);
    model.addAttribute("code", code);
    model.addAttribute("type", type);
    model.addAttribute("model", modelText);
    model.addAttribute("hourMeter", hourMeter);
    return FORM;
  }
}
