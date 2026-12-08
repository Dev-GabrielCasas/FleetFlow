package com.fleetflow.permissions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.identity.AccessControl;
import com.fleetflow.identity.CurrentUser;
import com.fleetflow.identity.Permission;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.internal.security.AuthenticatedUser;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** requirePermission com um usuário "de mentira" no contexto de segurança (sem banco). */
class AccessControlTest {

  private final AccessControl accessControl = new AccessControl();

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  private static void loginAs(Role role, UUID accountId) {
    AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), accountId, role, "x@y.com", false);
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
  }

  @Test
  @DisplayName("sem login, tudo é negado")
  void anonymousIsDenied() {
    assertThat(accessControl.current()).isEmpty();
    assertThatThrownBy(() -> accessControl.requirePermission(Permission.PRODUCTION_LOG_CREATE))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("com a permissão, devolve o usuário com o accountId da sessão")
  void allowedReturnsTheUser() {
    UUID account = UUID.randomUUID();
    loginAs(Role.ADMIN, account);

    CurrentUser user = accessControl.requirePermission(Permission.USER_MANAGE);

    assertThat(user.accountId()).isEqualTo(account);
    assertThat(user.role()).isEqualTo(Role.ADMIN);
  }

  @Test
  @DisplayName("sem a permissão, nega (operador tentando gerenciar usuários)")
  void missingPermissionIsDenied() {
    loginAs(Role.OPERATOR, UUID.randomUUID());

    assertThatThrownBy(() -> accessControl.requirePermission(Permission.USER_MANAGE))
        .isInstanceOf(AccessDeniedException.class);
    assertThat(accessControl.requirePermission(Permission.PRODUCTION_LOG_CREATE).role())
        .isEqualTo(Role.OPERATOR);
  }

  @Test
  @DisplayName("com o código do MFA pendente, ainda não é 'alguém logado'")
  void pendingMfaIsNotLoggedIn() {
    AuthenticatedUser user =
        new AuthenticatedUser(UUID.randomUUID(), UUID.randomUUID(), Role.ADMIN, "x@y.com", false, true, false);
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));

    assertThat(accessControl.current()).isEmpty();
    assertThatThrownBy(() -> accessControl.requirePermission(Permission.USER_MANAGE))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("quem ainda deve a configuração obrigatória do MFA não executa ações protegidas")
  void mandatoryMfaSetupBlocksActions() {
    AuthenticatedUser user =
        new AuthenticatedUser(UUID.randomUUID(), UUID.randomUUID(), Role.ADMIN, "x@y.com", false, false, true);
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));

    assertThatThrownBy(() -> accessControl.requirePermission(Permission.USER_MANAGE))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("requireAnyPermission aceita quem tem UMA das permissões e nega quem não tem nenhuma")
  void anyPermission() {
    loginAs(Role.OPERATOR, UUID.randomUUID());
    assertThat(
            accessControl
                .requireAnyPermission(Permission.FLEET_MANAGE, Permission.PRODUCTION_LOG_CREATE)
                .role())
        .isEqualTo(Role.OPERATOR);
    assertThatThrownBy(
            () -> accessControl.requireAnyPermission(Permission.FLEET_MANAGE, Permission.USER_MANAGE))
        .isInstanceOf(AccessDeniedException.class);

    SecurityContextHolder.clearContext();
    assertThatThrownBy(() -> accessControl.requireAnyPermission(Permission.FLEET_MANAGE))
        .isInstanceOf(AccessDeniedException.class);
  }
}
