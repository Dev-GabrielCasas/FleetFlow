package com.fleetflow.fleet.internal;

import com.fleetflow.fleet.EquipmentData;
import com.fleetflow.fleet.EquipmentStatus;
import com.fleetflow.fleet.EquipmentType;
import com.fleetflow.fleet.MeterUnit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Ativo da empresa (máquina, veículo ou equipamento). Interno ao módulo fleet. */
@Entity
@Table(name = "equipment")
public class Equipment {

  @Id private UUID id;

  @Column(name = "account_id", nullable = false, updatable = false)
  private UUID accountId;

  @Column(name = "unit_id", nullable = false)
  private UUID unitId;

  @Column(nullable = false)
  private String code;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private EquipmentType type;

  private String brand;

  private String model;

  @Column(name = "model_year")
  private Integer modelYear;

  private String plate;

  @Column(name = "serial_number")
  private String serialNumber;

  @Enumerated(EnumType.STRING)
  @Column(name = "meter_unit", nullable = false)
  private MeterUnit meterUnit;

  @Column(name = "meter_reading", nullable = false)
  private BigDecimal meterReading;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private EquipmentStatus status;

  @Column(nullable = false)
  private boolean active;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Equipment() {}

  /** Os dados já chegam validados e normalizados pelo FleetService. */
  public static Equipment create(UUID accountId, UUID unitId, EquipmentData data) {
    Equipment e = new Equipment();
    e.id = UUID.randomUUID();
    e.accountId = accountId;
    e.unitId = unitId;
    e.status = EquipmentStatus.AVAILABLE;
    e.active = true;
    e.createdAt = Instant.now();
    e.apply(data);
    return e;
  }

  public void apply(EquipmentData data) {
    this.code = data.code();
    this.type = data.type();
    this.brand = data.brand();
    this.model = data.model();
    this.modelYear = data.modelYear();
    this.plate = data.plate();
    this.serialNumber = data.serialNumber();
    this.meterUnit = data.meterUnit();
    this.meterReading = data.meterReading();
    if (data.unitId() != null) {
      this.unitId = data.unitId();
    }
  }

  public void setMeterReading(BigDecimal meterReading) {
    this.meterReading = meterReading;
  }

  public void setStatus(EquipmentStatus status) {
    this.status = status;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public UUID getId() {
    return id;
  }

  public UUID getUnitId() {
    return unitId;
  }

  public String getCode() {
    return code;
  }

  public EquipmentType getType() {
    return type;
  }

  public String getBrand() {
    return brand;
  }

  public String getModel() {
    return model;
  }

  public Integer getModelYear() {
    return modelYear;
  }

  public String getPlate() {
    return plate;
  }

  public String getSerialNumber() {
    return serialNumber;
  }

  public MeterUnit getMeterUnit() {
    return meterUnit;
  }

  public BigDecimal getMeterReading() {
    return meterReading;
  }

  public EquipmentStatus getStatus() {
    return status;
  }

  public boolean isActive() {
    return active;
  }
}
