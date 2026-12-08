package com.fleetflow.fleet.internal;

import com.fleetflow.fleet.EquipmentType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Máquina da empresa. Interna ao módulo fleet: os outros módulos usam EquipmentSummary. */
@Entity
@Table(name = "equipment")
public class Equipment {

  @Id private UUID id;

  @Column(name = "account_id", nullable = false, updatable = false)
  private UUID accountId;

  @Column(name = "unit_id", nullable = false, updatable = false)
  private UUID unitId;

  @Column(nullable = false)
  private String code;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private EquipmentType type;

  private String model;

  @Column(name = "hour_meter", nullable = false)
  private BigDecimal hourMeter;

  @Column(nullable = false)
  private boolean active;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Equipment() {}

  public Equipment(
      UUID accountId,
      UUID unitId,
      String code,
      EquipmentType type,
      String model,
      BigDecimal hourMeter) {
    this.id = UUID.randomUUID();
    this.accountId = accountId;
    this.unitId = unitId;
    this.code = code;
    this.type = type;
    this.model = model;
    this.hourMeter = hourMeter;
    this.active = true;
    this.createdAt = Instant.now();
  }

  public void update(String code, EquipmentType type, String model, BigDecimal hourMeter) {
    this.code = code;
    this.type = type;
    this.model = model;
    this.hourMeter = hourMeter;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public UUID getId() {
    return id;
  }

  public String getCode() {
    return code;
  }

  public EquipmentType getType() {
    return type;
  }

  public String getModel() {
    return model;
  }

  public BigDecimal getHourMeter() {
    return hourMeter;
  }

  public boolean isActive() {
    return active;
  }
}
