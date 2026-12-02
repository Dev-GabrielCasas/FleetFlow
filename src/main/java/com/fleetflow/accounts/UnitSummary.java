package com.fleetflow.accounts;

import java.util.UUID;

/** Visão pública de uma unidade (CNPJ). */
public record UnitSummary(UUID id, String name, String cnpj) {}
