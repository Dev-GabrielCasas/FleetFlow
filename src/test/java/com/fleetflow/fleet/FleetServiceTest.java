package com.fleetflow.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.CreatedOperator;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.UserSummary;
import com.fleetflow.identity.internal.security.AuthenticatedUser;
import com.fleetflow.shared.db.AccountScope;
import com.fleetflow.support.IdentityTestSupport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Equipamentos e obras contra o banco real (RLS incluso), com o "usuário logado" simulado. */
class FleetServiceTest extends IdentityTestSupport {

  @Autowired FleetService fleet;
  @Autowired AccountScope scope;
  @PersistenceContext EntityManager em;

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
    return ((FleetException) e).code();
  }

  @Test
  @DisplayName("operador lista só os ativos, mas não cadastra nem vê a gestão")
  void operatorCanOnlyListActive() {
    AccountSummary account = newAccount("perm");
    loginAs(user(account, Role.ADMIN));
    EquipmentSummary d4 = fleet.createEquipment("D4 01", EquipmentType.TRATOR_ESTEIRA, null, BigDecimal.ZERO);
    EquipmentSummary old = fleet.createEquipment("D6 02", EquipmentType.TRATOR_ESTEIRA, null, BigDecimal.ZERO);
    fleet.setEquipmentActive(old.id(), false);
    fleet.createSite("Loteamento Dubai");

    CreatedOperator op = identityService.createOperator(account.id(), "joao", "João");
    loginAs(op.user());

    assertThat(fleet.listActiveEquipment()).extracting(EquipmentSummary::id).containsExactly(d4.id());
    assertThat(fleet.listActiveSites()).extracting(SiteSummary::name).containsExactly("Loteamento Dubai");
    assertThatThrownBy(() -> fleet.listEquipment()).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> fleet.createEquipment("X 1", EquipmentType.OUTRO, null, BigDecimal.ZERO))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> fleet.createSite("Obra")).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> fleet.setEquipmentActive(d4.id(), false))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("gestor cadastra; sem login nada é permitido")
  void managerManagesAnonymousDoesNot() {
    AccountSummary account = newAccount("ger");
    loginAs(user(account, Role.MANAGER));
    assertThat(fleet.createEquipment("CAT 320", EquipmentType.ESCAVADEIRA, "320D", new BigDecimal("10.5")).active())
        .isTrue();

    SecurityContextHolder.getContext().setAuthentication(null);
    assertThatThrownBy(() -> fleet.listActiveEquipment()).isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("cria equipamento limpando espaços; código repetido (sem diferenciar maiúsculas) é recusado")
  void createsAndRejectsDuplicates() {
    AccountSummary account = newAccount("dup");
    loginAs(user(account, Role.ADMIN));

    EquipmentSummary created =
        fleet.createEquipment("  D4   01 ", EquipmentType.TRATOR_ESTEIRA, "  CAT D4  ", new BigDecimal("1234.5"));

    assertThat(created.code()).isEqualTo("D4 01");
    assertThat(created.model()).isEqualTo("CAT D4");
    assertThat(created.hourMeter()).isEqualByComparingTo("1234.5");
    assertThat(created.active()).isTrue();
    assertThatThrownBy(() -> fleet.createEquipment("d4 01", EquipmentType.OUTRO, null, BigDecimal.ZERO))
        .isInstanceOf(FleetException.class)
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.DUPLICATE));
  }

  @Test
  @DisplayName("valida identificação, tipo e horímetro")
  void validatesInput() {
    AccountSummary account = newAccount("val");
    loginAs(user(account, Role.ADMIN));
    for (String bad : new String[] {"", "   ", "<script>", "x".repeat(31), "-D4"}) {
      assertThatThrownBy(() -> fleet.createEquipment(bad, EquipmentType.OUTRO, null, BigDecimal.ZERO))
          .as("código '%s'", bad)
          .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_CODE));
    }
    assertThatThrownBy(() -> fleet.createEquipment("A 1", null, null, BigDecimal.ZERO))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_TYPE));
    assertThatThrownBy(() -> fleet.createEquipment("A 1", EquipmentType.OUTRO, null, new BigDecimal("-1")))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_HOUR_METER));
    assertThatThrownBy(() -> fleet.createSite("   "))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_NAME));
  }

  @Test
  @DisplayName("horímetro aceita vírgula ou ponto e recusa lixo")
  void parsesHourMeter() {
    assertThat(HourMeter.parse("1234,5")).isEqualByComparingTo("1234.5");
    assertThat(HourMeter.parse(" 10.26 ")).isEqualByComparingTo("10.3");
    assertThat(HourMeter.parse("0")).isEqualByComparingTo("0");
    for (String bad : new String[] {null, "", "abc", "-1", "1e3x", "99999999"}) {
      assertThatThrownBy(() -> HourMeter.parse(bad)).isInstanceOf(FleetException.class);
    }
  }

  @Test
  @DisplayName("edita equipamento; mudar para código já usado é recusado")
  void updates() {
    AccountSummary account = newAccount("upd");
    loginAs(user(account, Role.ADMIN));
    EquipmentSummary a = fleet.createEquipment("A 1", EquipmentType.OUTRO, null, BigDecimal.ZERO);
    fleet.createEquipment("B 2", EquipmentType.OUTRO, null, BigDecimal.ZERO);

    EquipmentSummary changed =
        fleet.updateEquipment(a.id(), "A 10", EquipmentType.CARREGADEIRA, "950H", new BigDecimal("55"));

    assertThat(changed.code()).isEqualTo("A 10");
    assertThat(fleet.getEquipment(a.id()).type()).isEqualTo(EquipmentType.CARREGADEIRA);
    assertThatThrownBy(
            () -> fleet.updateEquipment(a.id(), "b 2", EquipmentType.OUTRO, null, BigDecimal.ZERO))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.DUPLICATE));
  }

  @Test
  @DisplayName("limite de equipamentos ativos da conta vale ao criar e ao reativar")
  void enforcesPlanLimit() {
    AccountSummary account = newAccount("lim");
    scope.run(
        account.id(),
        () ->
            em.createNativeQuery("update account set max_equipment = 2 where id = :id")
                .setParameter("id", account.id())
                .executeUpdate());
    loginAs(user(account, Role.ADMIN));

    EquipmentSummary one = fleet.createEquipment("E 1", EquipmentType.OUTRO, null, BigDecimal.ZERO);
    fleet.createEquipment("E 2", EquipmentType.OUTRO, null, BigDecimal.ZERO);
    assertThatThrownBy(() -> fleet.createEquipment("E 3", EquipmentType.OUTRO, null, BigDecimal.ZERO))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.LIMIT_REACHED));

    // Desativar libera uma vaga; reativar com o limite cheio é recusado.
    fleet.setEquipmentActive(one.id(), false);
    EquipmentSummary three = fleet.createEquipment("E 3", EquipmentType.OUTRO, null, BigDecimal.ZERO);
    assertThatThrownBy(() -> fleet.setEquipmentActive(one.id(), true))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.LIMIT_REACHED));
    assertThat(three.active()).isTrue();
  }

  @Test
  @DisplayName("obras: cria, renomeia, desativa, e não repete o nome")
  void sites() {
    AccountSummary account = newAccount("obra");
    loginAs(user(account, Role.ADMIN));

    SiteSummary dubai = fleet.createSite("  Loteamento   Dubai ");
    assertThat(dubai.name()).isEqualTo("Loteamento Dubai");
    assertThatThrownBy(() -> fleet.createSite("loteamento dubai"))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.DUPLICATE));

    fleet.renameSite(dubai.id(), "Loteamento Drefahl");
    assertThat(fleet.getSite(dubai.id()).name()).isEqualTo("Loteamento Drefahl");
    fleet.setSiteActive(dubai.id(), false);
    assertThat(fleet.listActiveSites()).isEmpty();
    assertThat(fleet.listSites()).hasSize(1);
    fleet.setSiteActive(dubai.id(), true);
    assertThat(fleet.listActiveSites()).hasSize(1);
  }

  @Test
  @DisplayName("uma empresa não enxerga nem altera equipamentos e obras de outra (RLS)")
  void isolatedBetweenAccounts() {
    AccountSummary a = newAccount("iso-a");
    AccountSummary b = newAccount("iso-b");
    loginAs(user(a, Role.ADMIN));
    EquipmentSummary eq = fleet.createEquipment("D4 01", EquipmentType.TRATOR_ESTEIRA, null, BigDecimal.ZERO);
    SiteSummary site = fleet.createSite("Obra A");

    loginAs(user(b, Role.ADMIN));
    assertThat(fleet.listEquipment()).isEmpty();
    assertThat(fleet.listSites()).isEmpty();
    // O mesmo código/nome na outra empresa é permitido (a unicidade é por conta).
    assertThat(fleet.createEquipment("D4 01", EquipmentType.OUTRO, null, BigDecimal.ZERO)).isNotNull();
    UUID eqId = eq.id();
    UUID siteId = site.id();
    for (Runnable attack :
        new Runnable[] {
          () -> fleet.getEquipment(eqId),
          () -> fleet.updateEquipment(eqId, "X", EquipmentType.OUTRO, null, BigDecimal.ZERO),
          () -> fleet.setEquipmentActive(eqId, false),
          () -> fleet.getSite(siteId),
          () -> fleet.renameSite(siteId, "Invadida"),
          () -> fleet.setSiteActive(siteId, false)
        }) {
      assertThatThrownBy(attack::run)
          .isInstanceOf(FleetException.class)
          .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.NOT_FOUND));
    }
    loginAs(user(a, Role.ADMIN));
    assertThat(fleet.getEquipment(eqId).active()).isTrue();
    assertThat(fleet.getSite(siteId).name()).isEqualTo("Obra A");
  }
}
