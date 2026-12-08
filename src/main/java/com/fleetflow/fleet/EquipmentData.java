package com.fleetflow.fleet;

import java.math.BigDecimal;

/** Dados de cadastro de um ativo (entrada do FleetService). Campos opcionais podem ser nulos. */
public record EquipmentData(
    String code,
    EquipmentType type,
    String brand,
    String model,
    Integer modelYear,
    String plate,
    String serialNumber,
    MeterUnit meterUnit,
    BigDecimal meterReading) {}
