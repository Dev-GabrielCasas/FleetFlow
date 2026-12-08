package com.fleetflow.permissions;

import static com.fleetflow.identity.Permission.ACCOUNT_SETTINGS;
import static com.fleetflow.identity.Permission.FLEET_MANAGE;
import static com.fleetflow.identity.Permission.PRODUCTION_LOG_CREATE;
import static com.fleetflow.identity.Permission.REPORTS_VIEW;
import static com.fleetflow.identity.Permission.USER_MANAGE;
import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.identity.Permission;
import com.fleetflow.identity.Permissions;
import com.fleetflow.identity.Role;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A matriz de permissões escrita "à mão" no teste, de propósito duplicada em relação ao código:
 * qualquer mudança em {@link Permissions} obriga a mudar este arquivo também, e essa mudança
 * aparece no code review. É o teste que impede um perfil de ganhar acesso por descuido (RF-05).
 */
class PermissionsMatrixTest {

  private static final Map<Role, Set<Permission>> EXPECTED = new EnumMap<>(Role.class);

  static {
    EXPECTED.put(Role.ADMIN, EnumSet.allOf(Permission.class));
    EXPECTED.put(Role.MANAGER, EnumSet.of(FLEET_MANAGE, PRODUCTION_LOG_CREATE, REPORTS_VIEW));
    EXPECTED.put(Role.OPERATOR, EnumSet.of(PRODUCTION_LOG_CREATE));
  }

  @Test
  @DisplayName("cada perfil tem exatamente as permissões esperadas")
  void matrixMatchesExpectation() {
    for (Role role : Role.values()) {
      assertThat(Permissions.of(role)).as("permissões de " + role).isEqualTo(EXPECTED.get(role));
    }
  }

  @Test
  @DisplayName("todo perfil e toda permissão estão cobertos pela tabela do teste")
  void everythingIsCovered() {
    assertThat(EXPECTED.keySet()).containsExactlyInAnyOrder(Role.values());
    // Se alguém criar uma Permission nova, este teste obriga a decidir quem a recebe aqui.
    Set<Permission> known = EnumSet.noneOf(Permission.class);
    EXPECTED.values().forEach(known::addAll);
    assertThat(known).containsExactlyInAnyOrder(Permission.values());
  }

  @Test
  @DisplayName("o operador não acessa nada de gestão")
  void operatorHasNoManagementAccess() {
    for (Permission permission : Arrays.asList(USER_MANAGE, ACCOUNT_SETTINGS, FLEET_MANAGE, REPORTS_VIEW)) {
      assertThat(Permissions.allows(Role.OPERATOR, permission)).as(permission.name()).isFalse();
    }
  }

  @Test
  @DisplayName("só o administrador gerencia usuários e a conta")
  void onlyAdminManagesUsersAndAccount() {
    assertThat(Permissions.allows(Role.MANAGER, USER_MANAGE)).isFalse();
    assertThat(Permissions.allows(Role.MANAGER, ACCOUNT_SETTINGS)).isFalse();
    assertThat(Permissions.allows(Role.ADMIN, USER_MANAGE)).isTrue();
  }

  @Test
  @DisplayName("sem perfil ou sem permissão, a resposta é negar")
  void nullsAreDenied() {
    assertThat(Permissions.allows(null, USER_MANAGE)).isFalse();
    assertThat(Permissions.allows(Role.ADMIN, null)).isFalse();
  }
}
