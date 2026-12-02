package com.fleetflow.isolation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.support.PostgresIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Prova que a "fundação" do isolamento está correta. Se a aplicação conectasse como superusuário
 * ou dono, o RLS seria ignorado e todos os outros testes de isolamento passariam sem valor.
 */
class DatabaseSecurityTest extends PostgresIntegrationTest {

  @Autowired JdbcTemplate jdbc;

  @Test
  @DisplayName("a aplicação conecta com papel restrito: não é superusuário nem ignora RLS")
  void applicationRoleIsRestricted() {
    assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("fleetflow_app");

    Boolean dangerous =
        jdbc.queryForObject(
            "select rolsuper or rolbypassrls from pg_roles where rolname = current_user",
            Boolean.class);
    assertThat(dangerous).isFalse();
  }

  @Test
  @DisplayName("toda tabela de negócio tem RLS forçado (exceções: histórico do Flyway e auth_*)")
  void everyBusinessTableHasForcedRls() {
    // Guardião: uma tabela nova sem RLS faz este teste falhar.
    // Exceção por convenção (ADR-016): tabelas "auth_*" não têm RLS, porque são consultadas antes
    // de sabermos a conta (clique no link do e-mail, tentativa de login). Uma tabela de negócio
    // NUNCA pode usar esse prefixo para escapar do teste: revise isso em code review.
    List<String> withoutRls =
        jdbc.queryForList(
            """
            select c.relname
              from pg_class c
              join pg_namespace n on n.oid = c.relnamespace
             where n.nspname = 'public'
               and c.relkind = 'r'
               and c.relname <> 'flyway_schema_history'
               and left(c.relname, 5) <> 'auth_'
               and not (c.relrowsecurity and c.relforcerowsecurity)
            """,
            String.class);

    assertThat(withoutRls).as("tabelas sem RLS forçado").isEmpty();
  }
}
