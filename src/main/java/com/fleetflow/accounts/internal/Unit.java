package com.fleetflow.accounts.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Unidade (CNPJ) de uma conta. No MVP toda conta nasce com uma unidade (RF-09). */
@Entity
@Table(name = "unit")
public class Unit {

  @Id private UUID id;

  // Guardamos só o id da conta (sem @ManyToOne) para manter a entidade simples e evitar
  // carregamentos preguiçosos fora da transação.
  @Column(name = "account_id", nullable = false, updatable = false)
  private UUID accountId;

  @Column(nullable = false)
  private String name;

  private String cnpj;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Unit() {}

  public Unit(UUID id, UUID accountId, String name, String cnpj) {
    this.id = id;
    this.accountId = accountId;
    this.name = name;
    this.cnpj = cnpj;
    this.createdAt = Instant.now();
  }

  /** Os dados já chegam validados e normalizados pelo AccountService. */
  public void update(String name, String cnpj) {
    this.name = name;
    this.cnpj = cnpj;
  }

  public UUID getId() {
    return id;
  }

  public UUID getAccountId() {
    return accountId;
  }

  public String getName() {
    return name;
  }

  public String getCnpj() {
    return cnpj;
  }
}
