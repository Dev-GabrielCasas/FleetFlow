package com.fleetflow.fleet.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Obra (local de trabalho), ex.: "Loteamento Dubai". Interna ao módulo fleet. */
@Entity
@Table(name = "site")
public class Site {

  @Id private UUID id;

  @Column(name = "account_id", nullable = false, updatable = false)
  private UUID accountId;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false)
  private boolean active;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Site() {}

  public Site(UUID accountId, String name) {
    this.id = UUID.randomUUID();
    this.accountId = accountId;
    this.name = name;
    this.active = true;
    this.createdAt = Instant.now();
  }

  public void rename(String name) {
    this.name = name;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public UUID getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public boolean isActive() {
    return active;
  }
}
