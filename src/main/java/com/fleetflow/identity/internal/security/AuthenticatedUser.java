package com.fleetflow.identity.internal.security;

import com.fleetflow.identity.Role;
import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * O usuário guardado na sessão. É Serializable porque o Spring Session grava a sessão no Postgres.
 *
 * <p>Só guardamos o necessário; NUNCA o hash da senha. O "username" do Spring é o id do usuário:
 * é ele que vira principal_name na tabela de sessões, permitindo encerrar as sessões de alguém
 * pelo id (ver SessionRevoker). Se alguma classe aqui mudar, sessões antigas deixam de ser lidas
 * (o usuário só precisa entrar de novo).
 *
 * <p>Estados do login em duas etapas:
 *
 * <ul>
 *   <li>{@code mfaPending}: a senha foi aceita, mas falta o código. Até lá, só a tela do código.
 *   <li>{@code mfaSetupRequired}: perfil que EXIGE MFA e ainda não configurou. Até configurar, só
 *       a tela de configuração.
 * </ul>
 */
public record AuthenticatedUser(
    UUID userId,
    UUID accountId,
    Role role,
    String login,
    boolean mustChangePassword,
    boolean mfaPending,
    boolean mfaSetupRequired)
    implements UserDetails, Serializable {

  @Serial private static final long serialVersionUID = 2L;

  /** Atalho para quem não usa MFA (testes e telas simples). */
  public AuthenticatedUser(
      UUID userId, UUID accountId, Role role, String login, boolean mustChangePassword) {
    this(userId, accountId, role, login, mustChangePassword, false, false);
  }

  /** O código foi aceito. */
  public AuthenticatedUser withMfaVerified() {
    return new AuthenticatedUser(userId, accountId, role, login, mustChangePassword, false, false);
  }

  /** O usuário acabou de configurar o MFA (e provou o código na configuração). */
  public AuthenticatedUser withMfaEnabled() {
    return withMfaVerified();
  }

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
  }

  @Override
  public String getPassword() {
    return null;
  }

  @Override
  public String getUsername() {
    return userId.toString();
  }
}
