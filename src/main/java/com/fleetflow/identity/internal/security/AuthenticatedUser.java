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
 */
public record AuthenticatedUser(
    UUID userId, UUID accountId, Role role, String login, boolean mustChangePassword)
    implements UserDetails, Serializable {

  @Serial private static final long serialVersionUID = 1L;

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
