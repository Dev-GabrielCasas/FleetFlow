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

  @Column(name = "full_name")
  private String fullName;

  @Column(name = "password_hash", nullable = false)
  private String passwordHash;

  @Column(nullable = false)
  private boolean active;

  @Column(name = "email_verified_at")
  private Instant emailVerifiedAt;

  @Column(name = "must_change_password", nullable = false)
  private boolean mustChangePassword;

  @Column(name = "mfa_secret_enc")
  private String mfaSecretEnc;

  @Column(name = "mfa_enabled_at")
  private Instant mfaEnabledAt;

  @Column(name = "mfa_last_step")
  private Long mfaLastStep;

  @Column(name = "terms_version")
  private String termsVersion;

  @Column(name = "terms_accepted_at")
  private Instant termsAcceptedAt;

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

  /**
   * Primeiro administrador da conta, criado no cadastro da empresa. Guarda qual versão dos Termos
   * foi aceita e quando (LGPD).
   */
  public static AppUser registeredAdmin(
      UUID accountId,
      String fullName,
      String email,
      String passwordHash,
      String termsVersion,
      Instant termsAcceptedAt) {
    AppUser admin = withEmail(accountId, Role.ADMIN, email, passwordHash);
    admin.fullName = fullName;
    admin.termsVersion = termsVersion;
    admin.termsAcceptedAt = termsAcceptedAt;
    return admin;
  }

  /** Operador: entra por usuário@slug e nasce com senha provisória (troca obrigatória). */
  public static AppUser operator(
      UUID accountId, String username, String fullName, String passwordHash) {
    AppUser operator = new AppUser(accountId, Role.OPERATOR, null, username, passwordHash, true);
    operator.fullName = fullName;
    return operator;
  }

  /** Desativa o acesso. O histórico do usuário é preservado (nada é apagado). */
  public void deactivate() {
    this.active = false;
  }

  public void activate() {
    this.active = true;
  }

  /** Troca a senha. A troca encerra a obrigação de trocar a senha provisória. */
  public void changePassword(String newPasswordHash) {
    this.passwordHash = newPasswordHash;
    this.mustChangePassword = false;
  }

  /** Troca a senha sem exigir a atual (recuperação por link ou redefinição pelo administrador). */
  public void replacePassword(String newPasswordHash, boolean mustChangePassword) {
    this.passwordHash = newPasswordHash;
    this.mustChangePassword = mustChangePassword;
  }

  /** Guarda o segredo TOTP (já cifrado) ainda PENDENTE: o MFA só vale após enableMfa. */
  public void setMfaPendingSecret(String encryptedSecret) {
    if (isMfaEnabled()) {
      throw new IllegalStateException("MFA já ativo");
    }
    this.mfaSecretEnc = encryptedSecret;
  }

  public void enableMfa(Instant when, long step) {
    this.mfaEnabledAt = when;
    this.mfaLastStep = step;
  }

  /** Remove o MFA (usuário perdeu o celular). A pessoa precisará configurar de novo. */
  public void clearMfa() {
    this.mfaSecretEnc = null;
    this.mfaEnabledAt = null;
    this.mfaLastStep = null;
  }

  public boolean isMfaEnabled() {
    return mfaEnabledAt != null;
  }

  public String getMfaSecretEnc() {
    return mfaSecretEnc;
  }

  public String getPasswordHash() {
    return passwordHash;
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

  public String getFullName() {
    return fullName;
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
