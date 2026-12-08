package com.fleetflow.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Código de recuperação do MFA (uso único). Guarda só o hash. Interna ao módulo identity. */
@Entity
@Table(name = "mfa_recovery_code")
public class MfaRecoveryCode {

  @Id private UUID id;

  @Column(name = "account_id", nullable = false, updatable = false)
  private UUID accountId;

  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  @Column(name = "code_hash", nullable = false, updatable = false)
  private String codeHash;

  @Column(name = "used_at")
  private Instant usedAt;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected MfaRecoveryCode() {}

  public MfaRecoveryCode(UUID accountId, UUID userId, String codeHash) {
    this.id = UUID.randomUUID();
    this.accountId = accountId;
    this.userId = userId;
    this.codeHash = codeHash;
    this.createdAt = Instant.now();
  }
}
