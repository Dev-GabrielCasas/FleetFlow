package com.fleetflow.identity.internal.web;

import com.fleetflow.identity.internal.LegalDocuments;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Termos de Serviço e Política de Privacidade (rascunhos, ver LegalDocuments). */
@Controller
class LegalController {

  @GetMapping("/termos")
  String terms(Model model) {
    model.addAttribute("version", LegalDocuments.CURRENT_VERSION);
    return "legal/terms";
  }

  @GetMapping("/privacidade")
  String privacy(Model model) {
    model.addAttribute("version", LegalDocuments.CURRENT_VERSION);
    return "legal/privacy";
  }
}
