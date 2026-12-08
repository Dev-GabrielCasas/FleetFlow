package com.fleetflow.identity;

/**
 * Ações protegidas do sistema (RF-05: permissões explícitas).
 *
 * <p>Cada módulo novo acrescenta aqui as suas permissões E a linha correspondente em
 * {@link Permissions}. O teste PermissionsMatrixTest falha se uma permissão ficar sem regra, então
 * é impossível "esquecer" de decidir quem pode o quê.
 */
public enum Permission {
  /** Criar, editar, desativar usuários e redefinir senhas (RF-07, RF-20). */
  USER_MANAGE,
  /** Dados da empresa e configurações da conta. */
  ACCOUNT_SETTINGS,
  /** Cadastrar e editar equipamentos e obras (RF-10, RF-11). */
  FLEET_MANAGE,
  /** Lançar apontamento de produção (RF-13). O operador faz o seu dia a dia aqui. */
  PRODUCTION_LOG_CREATE,
  /** Ver painel e relatórios de gestão (dashboard, CSV). O operador não acessa (RF-05). */
  REPORTS_VIEW
}
