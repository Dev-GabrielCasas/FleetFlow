package com.fleetflow.isolation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.UserSummary;
import com.fleetflow.shared.db.AccountScope;
import com.fleetflow.support.IdentityTestSupport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** US-05 aplicada a usuários: a conta A não enxerga nem altera usuários da conta B. */
class UserIsolationTest extends IdentityTestSupport {

  @Autowired AccountScope scope;
  @PersistenceContext EntityManager em;

  AccountSummary accountA;
  AccountSummary accountB;
  UserSummary adminOfB;

  @BeforeEach
  void setUp() {
    accountA = newAccount("alfa");
    accountB = newAccount("beta");
    identityService.createWithEmail(
        accountA.id(), Role.ADMIN, "dono-" + suffix() + "@alfa.com.br", STRONG_PASSWORD);
    adminOfB =
        identityService.createWithEmail(
            accountB.id(), Role.ADMIN, "dono-" + suffix() + "@beta.com.br", STRONG_PASSWORD);
  }

  private long countUsersVisibleTo(java.util.UUID callerAccount, String where, Object param) {
    return scope.call(
        callerAccount,
        () ->
            ((Number)
                    em.createNativeQuery("select count(*) from app_user where " + where)
                        .setParameter("p", param)
                        .getSingleResult())
                .longValue());
  }

  @Test
  @DisplayName("A não lê usuários de B, mesmo conhecendo o id")
  void aCannotReadUsersOfB() {
    assertThat(countUsersVisibleTo(accountA.id(), "id = :p", adminOfB.id())).isZero();
    // controle: B enxerga o próprio usuário, então o zero acima não é "tudo quebrado".
    assertThat(countUsersVisibleTo(accountB.id(), "id = :p", adminOfB.id())).isEqualTo(1);
  }

  @Test
  @DisplayName("A não consegue criar usuário dentro da conta de B")
  void aCannotInsertUserIntoB() {
    assertThatThrownBy(
            () ->
                scope.run(
                    accountA.id(),
                    () ->
                        em.createNativeQuery(
                                "insert into app_user (id, account_id, role, email, password_hash) "
                                    + "values (gen_random_uuid(), :other, 'ADMIN', "
                                    + "'intruso@x.com', 'x')")
                            .setParameter("other", accountB.id())
                            .executeUpdate()))
        .hasStackTraceContaining("row-level security");
  }

  @Test
  @DisplayName("A não desativa nem altera usuários de B")
  void aCannotUpdateUsersOfB() {
    int updated =
        scope.call(
            accountA.id(),
            () ->
                em.createNativeQuery("update app_user set active = false where id = :id")
                    .setParameter("id", adminOfB.id())
                    .executeUpdate());
    assertThat(updated).isZero();
    assertThat(countUsersVisibleTo(accountB.id(), "id = :p and active", adminOfB.id()))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("sem contexto de conta, usuários não aparecem em consulta direta")
  void withoutContextNoUsersAreVisible() {
    assertThat(jdbc.queryForObject("select count(*) from app_user", Long.class)).isZero();
  }
}
