package com.fleetflow.fleet;

import java.math.BigDecimal;
import java.util.UUID;

/** Visão pública de um equipamento. */
public record EquipmentSummary(
    UUID id, String code, EquipmentType type, String model, BigDecimal hourMeter, boolean active) {}
