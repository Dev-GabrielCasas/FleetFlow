package com.fleetflow.fleet;

import com.fleetflow.accounts.AccountService;
import com.fleetflow.accounts.UnitException;
import com.fleetflow.accounts.UnitSummary;
import com.fleetflow.identity.AccessControl;
import com.fleetflow.identity.CurrentUser;
import com.fleetflow.identity.Permission;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Empresas do grupo (unidades/CNPJs), RF-09: "Irineu Imóveis", "GF"... Cada ativo pertence a uma.
 *
 * <p>Mora no módulo fleet (e não em accounts) porque precisa checar permissão, e o módulo accounts
 * não conhece usuários (identity depende de accounts, não o contrário). Quem cria e edita empresas
 * é quem tem ACCOUNT_SETTINGS (administrador); quem gerencia a frota só as lista, para escolher
 * a dona de cada ativo.
 */
@Service
public class CompanyService {

  private final AccessControl access;
  private final AccountService accounts;

  public CompanyService(AccessControl access, AccountService accounts) {
    this.access = access;
    this.accounts = accounts;
  }

  /** Por nome. Serve a quem gerencia a conta e a quem gerencia a frota. */
  public List<UnitSummary> list() {
    CurrentUser caller =
        access.requireAnyPermission(Permission.ACCOUNT_SETTINGS, Permission.FLEET_MANAGE);
    return accounts.listUnits(caller.accountId());
  }

  /** Barra quem não pode criar ou editar empresas (usado antes de mostrar o formulário). */
  public void requireCanManage() {
    access.requirePermission(Permission.ACCOUNT_SETTINGS);
  }

  public UnitSummary get(UUID id) {
    CurrentUser caller = access.requirePermission(Permission.ACCOUNT_SETTINGS);
    return accounts
        .findUnit(caller.accountId(), id)
        .orElseThrow(() -> new UnitException(UnitException.NOT_FOUND));
  }

  public UnitSummary create(String name, String cnpj) {
    CurrentUser caller = access.requirePermission(Permission.ACCOUNT_SETTINGS);
    return accounts.createUnit(caller.accountId(), name, cnpj);
  }

  public UnitSummary update(UUID id, String name, String cnpj) {
    CurrentUser caller = access.requirePermission(Permission.ACCOUNT_SETTINGS);
    return accounts.updateUnit(caller.accountId(), id, name, cnpj);
  }
}
