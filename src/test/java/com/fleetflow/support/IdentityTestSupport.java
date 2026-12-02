package com.fleetflow.support;

import com.fleetflow.accounts.AccountService;
import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.IdentityService;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Base para testes que precisam de contas e usuários. Cada chamada gera dados únicos. */
public abstract class IdentityTestSupport extends PostgresIntegrationTest {

  protected static final String STRONG_PASSWORD = "Trator-Amarelo-2026";

  @Autowired protected AccountService accountService;
  @Autowired protected IdentityService identityService;
  @Autowired protected JdbcTemplate jdbc; // conexão crua, SEM contexto de conta

  /** Sufixo curto e aleatório: o banco é compartilhado entre os testes da execução. */
  protected static String suffix() {
    return UUID.randomUUID().toString().substring(0, 8);
  }

  protected AccountSummary newAccount(String prefix) {
    return accountService.register("Empresa " + prefix, prefix + "-" + suffix());
  }
}
