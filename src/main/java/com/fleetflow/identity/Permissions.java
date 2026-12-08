package com.fleetflow.identity;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * A matriz "perfil x permissão". Fica num lugar só, em código, para ser lida e testada de uma vez.
 *
 * <p>Regra de ouro: o que não está listado aqui é NEGADO. As telas escondem botões por
 * conveniência, mas quem realmente protege é o serviço, que chama {@link
 * AccessControl#requirePermission(Permission)}.
 */
public final class Permissions {

  private static final Map<Role, Set<Permission>> MATRIX = new EnumMap<>(Role.class);

  static {
    MATRIX.put(Role.ADMIN, EnumSet.allOf(Permission.class));
    MATRIX.put(
        Role.MANAGER,
        EnumSet.of(Permission.FLEET_MANAGE, Permission.PRODUCTION_LOG_CREATE, Permission.REPORTS_VIEW));
    MATRIX.put(Role.OPERATOR, EnumSet.of(Permission.PRODUCTION_LOG_CREATE));
  }

  private Permissions() {}

  public static boolean allows(Role role, Permission permission) {
    return role != null && permission != null && MATRIX.getOrDefault(role, Set.of()).contains(permission);
  }

  public static Set<Permission> of(Role role) {
    return Set.copyOf(MATRIX.getOrDefault(role, Set.of()));
  }
}
