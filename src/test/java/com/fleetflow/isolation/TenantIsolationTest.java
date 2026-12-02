package com.fleetflow.isolation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.accounts.AccountService;
import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.accounts.UnitSummary;
import com.fleetflow.shared.db.AccountScope;
import com.fleetflow.support.PostgresIntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * US-05 (Isolamento): a conta A não lê, edita nem apaga registros da conta B, nem forjando
 * identificadores. Uma consulta sem contexto de conta retorna vazio.
 *
 * <p>Este conjunto vai virar um check obrigatório do CI (bloqueia o merge).
 */
class TenantIsolationTest extends PostgresIntegrationTest {

  @Autowired AccountService accountService;
  @Autowired AccountScope scope;
  @Autowired JdbcTemplate jdbc; // conexão "crua", SEM contexto de conta
  @PersistenceContext EntityManager em;

  AccountSummary accountA;
  AccountSummary accountB;
  UnitSummary unitOfB;

  @BeforeEach
  void createTwoAccounts() {
    // Slugs aleatórios: o banco é compartilhado entre os testes da execução.
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    accountA = accountService.register("Terra Alfa", "alfa-" + suffix);
    accountB = accountService.register("Beta Transportes", "beta-" + suffix);
    unitOfB = accountService.listUnits(accountB.id()).getFirst();
  }

  @Test
  @DisplayName("cada conta nasce com exatamente uma unidade, e só enxerga a sua")
  void eachAccountSeesOnlyItsOwnUnit() {
    assertThat(accountService.listUnits(accountA.id())).hasSize(1);
    assertThat(accountService.listUnits(accountA.id()))
        .extracting(UnitSummary::id)
        .doesNotContain(unitOfB.id());
  }

  @Test
  @DisplayName("A não lê a conta de B, mesmo conhecendo o id")
  void aCannotReadB() {
    assertThat(accountService.findById(accountA.id(), accountB.id())).isEmpty();
    // controle: A lê a própria conta, então o vazio acima não é "tudo quebrado".
    assertThat(accountService.findById(accountA.id(), accountA.id())).isPresent();
  }

  @Test
  @DisplayName("A não edita nem apaga dados de B, mesmo forjando identificadores")
  void aCannotUpdateOrDeleteB() {
    int updated =
        scope.call(
            accountA.id(),
            () ->
                em.createNativeQuery("update account set name = 'HACKEADO' where id = :id")
                    .setParameter("id", accountB.id())
                    .executeUpdate());
    int deleted =
        scope.call(
            accountA.id(),
            () ->
                em.createNativeQuery("delete from unit where id = :id")
                    .setParameter("id", unitOfB.id())
                    .executeUpdate());

    assertThat(updated).as("linhas alteradas").isZero();
    assertThat(deleted).as("linhas apagadas").isZero();

    // B continua intacta.
    assertThat(accountService.findById(accountB.id(), accountB.id()))
        .get()
        .extracting(AccountSummary::name)
        .isEqualTo("Beta Transportes");
    assertThat(accountService.listUnits(accountB.id())).hasSize(1);
  }

  @Test
  @DisplayName("A não consegue gravar uma unidade em nome de B")
  void aCannotInsertIntoB() {
    assertThatThrownBy(
            () ->
                scope.run(
                    accountA.id(),
                    () ->
                        em.createNativeQuery(
                                "insert into unit (id, account_id, name) "
                                    + "values (gen_random_uuid(), :other, 'Intrusa')")
                            .setParameter("other", accountB.id())
                            .executeUpdate()))
        .hasStackTraceContaining("row-level security");
  }

  @Test
  @DisplayName("sem contexto de conta, as consultas retornam vazio")
  void withoutContextQueriesReturnEmpty() {
    // As duas contas existem (criadas no @BeforeEach), mas a conexão crua não tem contexto.
    assertThat(jdbc.queryForObject("select count(*) from account", Long.class)).isZero();
    assertThat(jdbc.queryForObject("select count(*) from unit", Long.class)).isZero();
  }

  @Test
  @DisplayName("o contexto não vaza pela conexão do pool depois da transação")
  void contextDoesNotLeakThroughConnectionPool() {
    // O pool padrão (HikariCP) tem 10 conexões. 30 rodadas garantem reuso das mesmas conexões.
    for (int i = 0; i < 30; i++) {
      accountService.listUnits(accountA.id()); // abre e fecha uma transação com contexto de A
      assertThat(jdbc.queryForObject("select count(*) from unit", Long.class))
          .as("rodada %d: conexão reaproveitada não pode manter o contexto de A", i)
          .isZero();
    }
  }
}
