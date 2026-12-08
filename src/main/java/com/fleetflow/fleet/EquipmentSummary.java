package com.fleetflow.fleet;

import java.math.BigDecimal;
import java.util.UUID;

/** Visão pública de um ativo. {@code companyName} é o nome da empresa dona (unidade). */
public record EquipmentSummary(
    UUID id,
    String code,
    EquipmentType type,
    String brand,
    String model,
    Integer modelYear,
    String plate,
    String serialNumber,
    MeterUnit meterUnit,
    BigDecimal meterReading,
    EquipmentStatus status,
    boolean active,
    UUID unitId,
    String companyName) {}
