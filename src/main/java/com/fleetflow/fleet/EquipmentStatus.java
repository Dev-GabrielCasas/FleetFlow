package com.fleetflow.fleet;

/**
 * Situação do ativo (RF-10). Quem muda: abrir/concluir manutenção (IN_MAINTENANCE) e o apontamento
 * de produção (IN_OPERATION), nos próximos PRs. Hoje todo ativo novo nasce AVAILABLE.
 */
public enum EquipmentStatus {
  AVAILABLE,
  IN_OPERATION,
  IN_MAINTENANCE
}
