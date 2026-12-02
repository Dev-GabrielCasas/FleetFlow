package com.fleetflow.accounts;

import java.util.UUID;

/** Visão pública de uma conta (DTO imutável). Outros módulos usam isto, nunca a entidade. */
public record AccountSummary(UUID id, String slug, String name, int maxEquipment) {}
