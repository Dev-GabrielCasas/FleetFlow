package com.fleetflow.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.accounts.UnitException;
import com.fleetflow.accounts.UnitSummary;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.UserSummary;
import com.fleetflow.identity.internal.security.AuthenticatedUser;
import com.fleetflow.support.IdentityTestSupport;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Empresas do grupo e a empresa dona de cada ativo, contra o banco real (RLS incluso). */
class CompanyServiceTest extends IdentityTestSupport {

  @Autowired CompanyService companies;
  @Autowired FleetService fleet;

  @AfterEach
  void clear() {
    SecurityContextHolder.getContext().setAuthentication(null);
  }

  private static void loginAs(UserSummary user) {
    AuthenticatedUser principal =
        new AuthenticatedUser(
            user.id(), user.accountId(), user.role(), String.valueOf(user.email()), false);
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
  }

  private UserSummary user(AccountSummary account, Role role) {
    return identityService.createWithEmail(
        account.id(), role, role.name().toLowerCase() + "-" + suffix() + "@teste.com.br", STRONG_PASSWORD);
  }

  private static String code(Throwable e) {
    return e instanceof UnitException u ? u.code() : ((FleetException) e).code();
  }

  private static EquipmentData data(String code, UUID unitId) {
    return new EquipmentData(
        code, EquipmentType.OUTRO, null, null, null, null, null, MeterUnit.HOURS, BigDecimal.ZERO, unitId);
  }

  @Test
  @DisplayName("só o administrador cria e edita empresas; o gestor apenas as lista")
  void permissions() {
    AccountSummary account = newAccount("perm");
    loginAs(user(account, Role.MANAGER));

    assertThat(companies.list()).isNotEmpty();
    assertThatThrownBy(() -> companies.create("GF", null)).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(companies::requireCanManage).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> companies.update(UUID.randomUUID(), "X", null))
        .isInstanceOf(AccessDeniedException.class);

    SecurityContextHolder.getContext().setAuthentication(null);
    assertThatThrownBy(companies::list).isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("admin cria empresa com CNPJ válido, edita e não repete nome nem CNPJ")
  void createsAndUpdates() {
    AccountSummary account = newAccount("emp");
    loginAs(user(account, Role.ADMIN));

    UnitSummary irineu = companies.create("  Irineu   Imóveis ", "11.222.333/0001-81");
    assertThat(irineu.name()).isEqualTo("Irineu Imóveis");
    assertThat(irineu.cnpj()).isEqualTo("11222333000181");
    UnitSummary gf = companies.create("GF", null);
    assertThat(gf.cnpj()).isNull();

    assertThat(companies.list()).extracting(UnitSummary::name).contains("Irineu Imóveis", "GF", "Matriz");

    assertThatThrownBy(() -> companies.create("irineu imóveis", null))
        .satisfies(e -> assertThat(code(e)).isEqualTo(UnitException.DUPLICATE));
    assertThatThrownBy(() -> companies.create("Outra", "11222333000181"))
        .satisfies(e -> assertThat(code(e)).isEqualTo(UnitException.DUPLICATE));
    assertThatThrownBy(() -> companies.create("Ruim", "11222333000182"))
        .satisfies(e -> assertThat(code(e)).isEqualTo(UnitException.INVALID_CNPJ));
    assertThatThrownBy(() -> companies.create("   ", null))
        .satisfies(e -> assertThat(code(e)).isEqualTo(UnitException.INVALID_NAME));

    UnitSummary renamed = companies.update(gf.id(), "GF Terraplanagem", "11.333.444/0001-65");
    assertThat(renamed.name()).isEqualTo("GF Terraplanagem");
    assertThat(companies.get(gf.id()).cnpj()).isEqualTo("11333444000165");
  }

  @Test
  @DisplayName("cada ativo tem sua empresa dona; sem escolher, usa a primeira; dá para filtrar")
  void assetsBelongToCompanies() {
    AccountSummary account = newAccount("dona");
    loginAs(user(account, Role.ADMIN));
    UnitSummary irineu = companies.create("Irineu", null);
    UnitSummary gf = companies.create("GF", null);

    EquipmentSummary d4 = fleet.createEquipment(data("D4 01", irineu.id()));
    EquipmentSummary caminhao = fleet.createEquipment(data("Caçamba 12", gf.id()));
    EquipmentSummary semEmpresa = fleet.createEquipment(data("Sem empresa", null));

    assertThat(d4.companyName()).isEqualTo("Irineu");
    assertThat(caminhao.companyName()).isEqualTo("GF");
    assertThat(semEmpresa.companyName()).as("primeira por nome: GF").isEqualTo("GF");

    assertThat(fleet.listEquipment("", null, irineu.id(), 0).items())
        .extracting(EquipmentSummary::code)
        .containsExactly("D4 01");
    assertThat(fleet.listEquipment("", null, gf.id(), 0).items()).hasSize(2);
    assertThat(fleet.listEquipment("", null, null, 0).totalItems()).isEqualTo(3);

    // Trocar a dona na edição.
    EquipmentSummary moved = fleet.updateEquipment(d4.id(), data("D4 01", gf.id()));
    assertThat(moved.companyName()).isEqualTo("GF");
    // Edição sem empresa informada mantém a atual.
    assertThat(fleet.updateEquipment(d4.id(), data("D4 01", null)).companyName()).isEqualTo("GF");
  }

  @Test
  @DisplayName("empresa de outra conta não pode ser usada nem enxergada (RLS)")
  void isolatedBetweenAccounts() {
    AccountSummary a = newAccount("iso-a");
    AccountSummary b = newAccount("iso-b");
    loginAs(user(a, Role.ADMIN));
    UnitSummary empresaA = companies.create("Empresa A", "11.222.333/0001-81");

    loginAs(user(b, Role.ADMIN));
    assertThat(companies.list()).extracting(UnitSummary::name).doesNotContain("Empresa A");
    assertThatThrownBy(() -> companies.get(empresaA.id()))
        .satisfies(e -> assertThat(code(e)).isEqualTo(UnitException.NOT_FOUND));
    assertThatThrownBy(() -> companies.update(empresaA.id(), "Invadida", null))
        .satisfies(e -> assertThat(code(e)).isEqualTo(UnitException.NOT_FOUND));
    assertThatThrownBy(() -> fleet.createEquipment(data("X 1", empresaA.id())))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_COMPANY));
    // O mesmo nome e o mesmo CNPJ na outra conta são permitidos (a unicidade é por conta).
    assertThat(companies.create("Empresa A", "11.222.333/0001-81")).isNotNull();

    loginAs(user(a, Role.ADMIN));
    assertThat(companies.get(empresaA.id()).name()).isEqualTo("Empresa A");
  }
}
