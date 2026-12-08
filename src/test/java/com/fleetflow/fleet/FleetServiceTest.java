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

/** Inventário e obras contra o banco real (RLS incluso), com o "usuário logado" simulado. */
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

  /** Dados mínimos válidos de um ativo; os testes trocam só o que interessa. */
  private static EquipmentData data(String code) {
    return data(code, EquipmentType.OUTRO, BigDecimal.ZERO);
  }

  private static EquipmentData data(String code, EquipmentType type, BigDecimal reading) {
    return new EquipmentData(code, type, null, null, null, null, null, MeterUnit.HOURS, reading);
  }

  private static SiteData site(String name) {
    return new SiteData(name, null, null);
  }

  // ---- permissões ----------------------------------------------------------------------------

  @Test
  @DisplayName("operador lista só os ativos, mas não cadastra nem vê a gestão")
  void operatorCanOnlyListActive() {
    AccountSummary account = newAccount("perm");
    loginAs(user(account, Role.ADMIN));
    EquipmentSummary d4 = fleet.createEquipment(data("D4 01", EquipmentType.TRATOR_ESTEIRA, BigDecimal.ZERO));
    EquipmentSummary old = fleet.createEquipment(data("D6 02", EquipmentType.TRATOR_ESTEIRA, BigDecimal.ZERO));
    fleet.setEquipmentActive(old.id(), false);
    fleet.createSite(site("Loteamento Dubai"));

    CreatedOperator op = identityService.createOperator(account.id(), "joao", "João");
    loginAs(op.user());

    assertThat(fleet.listActiveEquipment()).extracting(EquipmentSummary::id).containsExactly(d4.id());
    assertThat(fleet.listActiveSites()).extracting(SiteSummary::name).containsExactly("Loteamento Dubai");
    assertThatThrownBy(() -> fleet.listEquipment("", null, 0)).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> fleet.listSites("", 0)).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> fleet.createEquipment(data("X 1"))).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> fleet.createSite(site("Obra"))).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> fleet.updateMeterReading(d4.id(), BigDecimal.TEN))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> fleet.setEquipmentActive(d4.id(), false))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("gestor cadastra; sem login nada é permitido")
  void managerManagesAnonymousDoesNot() {
    AccountSummary account = newAccount("ger");
    loginAs(user(account, Role.MANAGER));
    assertThat(
            fleet.createEquipment(data("CAT 320", EquipmentType.ESCAVADEIRA, new BigDecimal("10.5"))).active())
        .isTrue();

    SecurityContextHolder.getContext().setAuthentication(null);
    assertThatThrownBy(() -> fleet.listActiveEquipment()).isInstanceOf(AccessDeniedException.class);
  }

  // ---- cadastro ------------------------------------------------------------------------------

  @Test
  @DisplayName("cadastra ativo completo (como a ficha da Caçamba 12), normalizando os campos")
  void createsFullAsset() {
    AccountSummary account = newAccount("full");
    loginAs(user(account, Role.ADMIN));

    EquipmentSummary truck =
        fleet.createEquipment(
            new EquipmentData(
                "  Caçamba   12 ",
                EquipmentType.CAMINHAO_CACAMBA,
                " Volkswagen ",
                "VW  32.380",
                2024,
                "tpj-3b57",
                " 9535H8TL5TR019422 ",
                MeterUnit.KM,
                new BigDecimal("15200.46")));

    assertThat(truck.code()).isEqualTo("Caçamba 12");
    assertThat(truck.brand()).isEqualTo("Volkswagen");
    assertThat(truck.model()).isEqualTo("VW 32.380");
    assertThat(truck.modelYear()).isEqualTo(2024);
    assertThat(truck.plate()).isEqualTo("TPJ3B57");
    assertThat(truck.serialNumber()).isEqualTo("9535H8TL5TR019422");
    assertThat(truck.meterUnit()).isEqualTo(MeterUnit.KM);
    assertThat(truck.meterReading()).isEqualByComparingTo("15200.5");
    assertThat(truck.status()).isEqualTo(EquipmentStatus.AVAILABLE);
    assertThat(truck.active()).isTrue();
  }

  @Test
  @DisplayName("identificação e placa repetidas (sem diferenciar maiúsculas) são recusadas")
  void rejectsDuplicates() {
    AccountSummary account = newAccount("dup");
    loginAs(user(account, Role.ADMIN));
    fleet.createEquipment(
        new EquipmentData("D4 01", EquipmentType.TRATOR_ESTEIRA, null, null, null, "ABC1D23", null, MeterUnit.HOURS, BigDecimal.ZERO));

    assertThatThrownBy(() -> fleet.createEquipment(data("d4 01")))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.DUPLICATE));
    assertThatThrownBy(
            () ->
                fleet.createEquipment(
                    new EquipmentData("Outro", EquipmentType.OUTRO, null, null, null, "abc-1d23", null, MeterUnit.KM, BigDecimal.ZERO)))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.DUPLICATE));
  }

  @Test
  @DisplayName("valida identificação, tipo, unidade, ano, placa e leitura")
  void validatesInput() {
    AccountSummary account = newAccount("val");
    loginAs(user(account, Role.ADMIN));
    for (String bad : new String[] {"", "   ", "<script>", "x".repeat(31), "-D4"}) {
      assertThatThrownBy(() -> fleet.createEquipment(data(bad)))
          .as("código '%s'", bad)
          .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_CODE));
    }
    assertThatThrownBy(() -> fleet.createEquipment(new EquipmentData("A 1", null, null, null, null, null, null, MeterUnit.HOURS, BigDecimal.ZERO)))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_TYPE));
    assertThatThrownBy(() -> fleet.createEquipment(new EquipmentData("A 1", EquipmentType.OUTRO, null, null, null, null, null, null, BigDecimal.ZERO)))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_UNIT));
    assertThatThrownBy(() -> fleet.createEquipment(new EquipmentData("A 1", EquipmentType.OUTRO, null, null, 1900, null, null, MeterUnit.HOURS, BigDecimal.ZERO)))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_YEAR));
    assertThatThrownBy(() -> fleet.createEquipment(new EquipmentData("A 1", EquipmentType.OUTRO, null, null, null, "ABC12", null, MeterUnit.HOURS, BigDecimal.ZERO)))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_PLATE));
    assertThatThrownBy(() -> fleet.createEquipment(data("A 1", EquipmentType.OUTRO, new BigDecimal("-1"))))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_METER));
    assertThatThrownBy(() -> fleet.createSite(site("   ")))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.INVALID_NAME));
  }

  @Test
  @DisplayName("leitura aceita vírgula ou ponto e recusa lixo")
  void parsesMeterReading() {
    assertThat(MeterReading.parse("1234,5")).isEqualByComparingTo("1234.5");
    assertThat(MeterReading.parse(" 10.26 ")).isEqualByComparingTo("10.3");
    assertThat(MeterReading.parse("0")).isEqualByComparingTo("0");
    for (String bad : new String[] {null, "", "abc", "-1", "1e3x", "99999999"}) {
      assertThatThrownBy(() -> MeterReading.parse(bad)).isInstanceOf(FleetException.class);
    }
  }

  // ---- leitura nunca diminui (RF-16) ----------------------------------------------------------

  @Test
  @DisplayName("a leitura sobe, repete, mas nunca diminui (nem pela edição completa)")
  void meterNeverDecreases() {
    AccountSummary account = newAccount("leit");
    loginAs(user(account, Role.ADMIN));
    EquipmentSummary a = fleet.createEquipment(data("A 1", EquipmentType.ESCAVADEIRA, new BigDecimal("100")));

    assertThat(fleet.updateMeterReading(a.id(), new BigDecimal("120.5")).meterReading()).isEqualByComparingTo("120.5");
    assertThat(fleet.updateMeterReading(a.id(), new BigDecimal("120.5")).meterReading()).isEqualByComparingTo("120.5");
    assertThatThrownBy(() -> fleet.updateMeterReading(a.id(), new BigDecimal("119.9")))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.METER_DECREASE));
    assertThatThrownBy(() -> fleet.updateEquipment(a.id(), data("A 1", EquipmentType.ESCAVADEIRA, new BigDecimal("50"))))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.METER_DECREASE));
    assertThat(fleet.getEquipment(a.id()).meterReading()).isEqualByComparingTo("120.5");
  }

  @Test
  @DisplayName("o banco também barra a diminuição da leitura (rede de segurança)")
  void databaseTriggerBlocksDecrease() {
    AccountSummary account = newAccount("trig");
    loginAs(user(account, Role.ADMIN));
    EquipmentSummary a = fleet.createEquipment(data("A 1", EquipmentType.ESCAVADEIRA, new BigDecimal("100")));

    assertThatThrownBy(
            () ->
                scope.run(
                    account.id(),
                    () ->
                        em.createNativeQuery("update equipment set meter_reading = 1 where id = :id")
                            .setParameter("id", a.id())
                            .executeUpdate()))
        .hasStackTraceContaining("nao pode diminuir");
  }

  // ---- edição, limite, busca -----------------------------------------------------------------

  @Test
  @DisplayName("edita ativo; mudar para identificação já usada é recusado")
  void updates() {
    AccountSummary account = newAccount("upd");
    loginAs(user(account, Role.ADMIN));
    EquipmentSummary a = fleet.createEquipment(data("A 1"));
    fleet.createEquipment(data("B 2"));

    EquipmentSummary changed =
        fleet.updateEquipment(
            a.id(),
            new EquipmentData("A 10", EquipmentType.CARREGADEIRA, "Cat", "950H", 2019, null, "SER123", MeterUnit.HOURS, new BigDecimal("55")));

    assertThat(changed.code()).isEqualTo("A 10");
    assertThat(fleet.getEquipment(a.id()).type()).isEqualTo(EquipmentType.CARREGADEIRA);
    assertThat(fleet.getEquipment(a.id()).serialNumber()).isEqualTo("SER123");
    assertThatThrownBy(() -> fleet.updateEquipment(a.id(), data("b 2", EquipmentType.OUTRO, new BigDecimal("55"))))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.DUPLICATE));
  }

  @Test
  @DisplayName("limite de ativos da conta vale ao criar e ao reativar")
  void enforcesPlanLimit() {
    AccountSummary account = newAccount("lim");
    scope.run(
        account.id(),
        () ->
            em.createNativeQuery("update account set max_equipment = 2 where id = :id")
                .setParameter("id", account.id())
                .executeUpdate());
    loginAs(user(account, Role.ADMIN));

    EquipmentSummary one = fleet.createEquipment(data("E 1"));
    fleet.createEquipment(data("E 2"));
    assertThatThrownBy(() -> fleet.createEquipment(data("E 3")))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.LIMIT_REACHED));

    fleet.setEquipmentActive(one.id(), false);
    EquipmentSummary three = fleet.createEquipment(data("E 3"));
    assertThatThrownBy(() -> fleet.setEquipmentActive(one.id(), true))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.LIMIT_REACHED));
    assertThat(three.active()).isTrue();
  }

  @Test
  @DisplayName("busca por texto (código, marca, modelo, placa, série), filtro de situação e paginação")
  void searchFilterAndPaging() {
    AccountSummary account = newAccount("busca");
    loginAs(user(account, Role.ADMIN));
    scope.run(
        account.id(),
        () ->
            em.createNativeQuery("update account set max_equipment = 100 where id = :id")
                .setParameter("id", account.id())
                .executeUpdate());
    fleet.createEquipment(
        new EquipmentData("Caçamba 12", EquipmentType.CAMINHAO_CACAMBA, "Volkswagen", "VW 32.380", 2024, "TPJ3B57", "9535H8TL5TR019422", MeterUnit.KM, BigDecimal.ZERO));
    fleet.createEquipment(
        new EquipmentData("HX260", EquipmentType.ESCAVADEIRA, "Hyundai", "HX260", null, null, "HBRBE748LS0080005", MeterUnit.HOURS, BigDecimal.ZERO));

    assertThat(fleet.listEquipment("caçamba", null, 0).items()).extracting(EquipmentSummary::code).containsExactly("Caçamba 12");
    assertThat(fleet.listEquipment("HYUNDAI", null, 0).items()).extracting(EquipmentSummary::code).containsExactly("HX260");
    assertThat(fleet.listEquipment("tpj3b", null, 0).items()).hasSize(1);
    assertThat(fleet.listEquipment("HBRBE748", null, 0).items()).hasSize(1);
    assertThat(fleet.listEquipment("", null, 0).totalItems()).isEqualTo(2);
    assertThat(fleet.listEquipment("%", null, 0).totalItems()).as("% digitado é ignorado").isEqualTo(2);
    assertThat(fleet.listEquipment("", EquipmentStatus.IN_MAINTENANCE, 0).items()).isEmpty();
    assertThat(fleet.listEquipment("", EquipmentStatus.AVAILABLE, 0).items()).hasSize(2);

    for (int i = 1; i <= 23; i++) {
      fleet.createEquipment(data(String.format("Item %02d", i)));
    }
    PageResult<EquipmentSummary> first = fleet.listEquipment("item", null, 0);
    assertThat(first.items()).hasSize(FleetService.PAGE_SIZE);
    assertThat(first.totalItems()).isEqualTo(23);
    assertThat(first.totalPages()).isEqualTo(2);
    assertThat(first.hasPrevious()).isFalse();
    assertThat(first.hasNext()).isTrue();
    assertThat(first.items().getFirst().code()).isEqualTo("Item 01");
    PageResult<EquipmentSummary> second = fleet.listEquipment("item", null, 1);
    assertThat(second.items()).hasSize(3);
    assertThat(second.hasNext()).isFalse();
  }

  // ---- obras ---------------------------------------------------------------------------------

  @Test
  @DisplayName("obras: cria com cliente e endereço, edita, conclui e reabre; nome não repete")
  void sites() {
    AccountSummary account = newAccount("obra");
    loginAs(user(account, Role.ADMIN));

    SiteSummary dubai = fleet.createSite(new SiteData("  Loteamento   Dubai ", " Dubai Empreendimentos ", " Rua A, 100 "));
    assertThat(dubai.name()).isEqualTo("Loteamento Dubai");
    assertThat(dubai.client()).isEqualTo("Dubai Empreendimentos");
    assertThat(dubai.address()).isEqualTo("Rua A, 100");
    assertThatThrownBy(() -> fleet.createSite(site("loteamento dubai")))
        .satisfies(e -> assertThat(code(e)).isEqualTo(FleetException.DUPLICATE));

    fleet.updateSite(dubai.id(), new SiteData("Loteamento Drefahl", null, null));
    assertThat(fleet.getSite(dubai.id()).name()).isEqualTo("Loteamento Drefahl");
    assertThat(fleet.getSite(dubai.id()).client()).isNull();

    fleet.setSiteActive(dubai.id(), false); // concluída
    assertThat(fleet.listActiveSites()).isEmpty();
    assertThat(fleet.listSites("", 0).items()).hasSize(1);
    assertThat(fleet.listSites("drefahl", 0).items()).hasSize(1);
    assertThat(fleet.listSites("inexistente", 0).items()).isEmpty();
    fleet.setSiteActive(dubai.id(), true); // reaberta
    assertThat(fleet.listActiveSites()).hasSize(1);
  }

  // ---- isolamento ----------------------------------------------------------------------------

  @Test
  @DisplayName("uma empresa não enxerga nem altera ativos e obras de outra (RLS)")
  void isolatedBetweenAccounts() {
    AccountSummary a = newAccount("iso-a");
    AccountSummary b = newAccount("iso-b");
    loginAs(user(a, Role.ADMIN));
    EquipmentSummary eq = fleet.createEquipment(data("D4 01", EquipmentType.TRATOR_ESTEIRA, BigDecimal.ZERO));
    SiteSummary site = fleet.createSite(site("Obra A"));

    loginAs(user(b, Role.ADMIN));
    assertThat(fleet.listEquipment("", null, 0).items()).isEmpty();
    assertThat(fleet.listSites("", 0).items()).isEmpty();
    // O mesmo código/nome na outra empresa é permitido (a unicidade é por conta).
    assertThat(fleet.createEquipment(data("D4 01"))).isNotNull();
    UUID eqId = eq.id();
    UUID siteId = site.id();
    for (Runnable attack :
        new Runnable[] {
          () -> fleet.getEquipment(eqId),
          () -> fleet.updateEquipment(eqId, data("X")),
          () -> fleet.updateMeterReading(eqId, new BigDecimal("999")),
          () -> fleet.setEquipmentActive(eqId, false),
          () -> fleet.getSite(siteId),
          () -> fleet.updateSite(siteId, site("Invadida")),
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
