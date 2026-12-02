package com.fleetflow.accounts.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Conta (grupo). Fica em "internal": outros módulos NÃO devem usar esta classe, só o
 * AccountService (porta pública do módulo).
 */
@Entity
@Table(name = "account")
public class Account {

  // O UUID é gerado pela aplicação (e não pelo banco) porque precisamos dele ANTES do insert:
  // ele vira o contexto da transação de cadastro (a política do RLS exige id = contexto).
  @Id private UUID id;

  @Column(nullable = false, unique = true)
  private String slug;

  @Column(nullable = false)
  private String name;

  @Column(name = "max_equipment", nullable = false)
  private int maxEquipment;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  /** Exigido pelo JPA. */
  protected Account() {}

  public Account(UUID id, String slug, String name, int maxEquipment) {
    this.id = id;
    this.slug = slug;
    this.name = name;
    this.maxEquipment = maxEquipment;
    this.createdAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public String getSlug() {
    return slug;
  }

  public String getName() {
    return name;
  }

  public int getMaxEquipment() {
    return maxEquipment;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
