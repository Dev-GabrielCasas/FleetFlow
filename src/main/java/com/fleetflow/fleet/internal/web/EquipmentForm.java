package com.fleetflow.fleet.internal.web;

import com.fleetflow.fleet.EquipmentData;
import com.fleetflow.fleet.EquipmentSummary;
import com.fleetflow.fleet.EquipmentType;
import com.fleetflow.fleet.FleetException;
import com.fleetflow.fleet.MeterReading;
import com.fleetflow.fleet.MeterUnit;
import java.util.UUID;

/**
 * O que a pessoa digitou no formulário, ainda como texto. Serve para devolver os campos
 * preenchidos quando há erro, e para converter em {@link EquipmentData}.
 */
public record EquipmentForm(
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

  static EquipmentForm empty() {
    return new EquipmentForm("", null, "", "", "", "", "", MeterUnit.HOURS, "0", null);
  }

  static EquipmentForm from(EquipmentSummary e) {
    return new EquipmentForm(
        e.code(),
        e.type(),
        nullToEmpty(e.brand()),
        nullToEmpty(e.model()),
        e.modelYear() == null ? "" : e.modelYear().toString(),
        nullToEmpty(e.plate()),
        nullToEmpty(e.serialNumber()),
        e.meterUnit(),
        e.meterReading().toPlainString(),
        e.unitId());
  }

  /** @throws FleetException se o ano ou a leitura não forem números válidos */
  EquipmentData toData() {
    Integer year = null;
    if (modelYear != null && !modelYear.isBlank()) {
      try {
        year = Integer.valueOf(modelYear.trim());
      } catch (NumberFormatException e) {
        throw new FleetException(FleetException.INVALID_YEAR);
      }
    }
    return new EquipmentData(
        code, type, brand, model, year, plate, serialNumber, meterUnit, MeterReading.parse(meterReading), unitId);
  }

  private static String nullToEmpty(String s) {
    return s == null ? "" : s;
  }
}
