package com.fleetflow.fleet;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Dados de cadastro de um ativo (entrada do FleetService). Campos opcionais podem ser nulos.
 *
 * @param unitId empresa dona do ativo. Nulo = a primeira empresa da conta (no cadastro) ou a atual
 *     (na edição)
 */
public record EquipmentData(
    String code,
    EquipmentType type,
    String brand,
    String model,
    Integer modelYear,
    String plate,
    String serialNumber,
    MeterUnit meterUnit,
    BigDecimal meterReading,
    UUID unitId) {

  /** Sem empresa informada (usa a padrão). */
  public EquipmentData(
      String code,
      EquipmentType type,
      String brand,
      String model,
      Integer modelYear,
      String plate,
      String serialNumber,
      MeterUnit meterUnit,
      BigDecimal meterReading) {
    this(code, type, brand, model, modelYear, plate, serialNumber, meterUnit, meterReading, null);
  }
}
