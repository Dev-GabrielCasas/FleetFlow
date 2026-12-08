package com.fleetflow.fleet.internal;

import com.fleetflow.fleet.SiteData;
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

  private String client;

  private String address;

  /** false = obra concluída (não aparece mais para lançar produção). */
  @Column(nullable = false)
  private boolean active;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Site() {}

  public static Site create(UUID accountId, SiteData data) {
    Site s = new Site();
    s.id = UUID.randomUUID();
    s.accountId = accountId;
    s.active = true;
    s.createdAt = Instant.now();
    s.apply(data);
    return s;
  }

  public void apply(SiteData data) {
    this.name = data.name();
    this.client = data.client();
    this.address = data.address();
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

  public String getClient() {
    return client;
  }

  public String getAddress() {
    return address;
  }

  public boolean isActive() {
    return active;
  }
}
