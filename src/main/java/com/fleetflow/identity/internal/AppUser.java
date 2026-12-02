package com.fleetflow.identity.internal;

import com.fleetflow.identity.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Usuário do sistema. Interna ao módulo identity: os outros módulos usam UserSummary. */
@Entity
@Table(name = "app_user")
public class AppUser {

  @Id private UUID id;

  @Column(name = "account_id", nullable = false, updatable = false)
  private UUID accountId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private Role role;

  private String email;

  private String username;

  @Column(name = "password_hash", nullable = false)
  private String passwordHash;

  @Column(nullable = false)
  private boolean active;

  @Column(name = "email_verified_at")
  private Instant emailVerifiedAt;

  @Column(name = "must_change_password", nullable = false)
  private boolean mustChangePassword;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected AppUser() {}

  private AppUser(
      UUID accountId,
      Role role,
      String email,
      String username,
      String passwordHash,
      boolean mustChangePassword) {
    this.id = UUID.randomUUID();
    this.accountId = accountId;
    this.role = role;
    this.email = email;
    this.username = username;
    this.passwordHash = passwordHash;
    this.active = true;
    this.mustChangePassword = mustChangePassword;
    this.createdAt = Instant.now();
  }

  /** Administrador ou gestor: entra por e-mail, que precisa ser confirmado. */
  public static AppUser withEmail(UUID accountId, Role role, String email, String passwordHash) {
    return new AppUser(accountId, role, email, null, passwordHash, false);
  }

  /** Operador: entra por usuário@slug e nasce com senha provisória (troca obrigatória). */
  public static AppUser operator(UUID accountId, String username, String passwordHash) {
    return new AppUser(accountId, Role.OPERATOR, null, username, passwordHash, true);
  }

  public void markEmailVerified(Instant when) {
    if (emailVerifiedAt == null) {
      emailVerifiedAt = when;
    }
  }

  public UUID getId() {
    return id;
  }

  public UUID getAccountId() {
    return accountId;
  }

  public Role getRole() {
    return role;
  }

  public String getEmail() {
    return email;
  }

  public String getUsername() {
    return username;
  }

  public boolean isActive() {
    return active;
  }

  public boolean isEmailVerified() {
    return emailVerifiedAt != null;
  }

  public boolean isMustChangePassword() {
    return mustChangePassword;
  }
}
