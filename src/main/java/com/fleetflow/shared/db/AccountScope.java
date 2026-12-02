package com.fleetflow.shared.db;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Executa um trecho de código DENTRO de uma transação "carimbada" com a conta atual.
 *
 * <p>Como funciona o isolamento (resumo para quem está aprendendo):
 *
 * <ol>
 *   <li>O banco tem políticas de RLS que só deixam enxergar linhas cujo account_id é igual a
 *       {@code app_account_id()}.
 *   <li>Essa função lê a variável de sessão {@code app.account_id}.
 *   <li>Aqui, no começo de cada transação, gravamos essa variável com {@code set_config(..., true)}.
 *       O {@code true} significa "vale só até o fim desta transação". Quando a transação termina, a
 *       variável some, então a conexão volta limpa para o pool (HikariCP). Esse é o ponto
 *       delicado do projeto, e os testes de isolamento o cobrem.
 * </ol>
 *
 * <p>Regra de uso: TODO acesso a tabelas de negócio passa por aqui. Fora daqui, o banco devolve
 * vazio.
 */
@Component
public class AccountScope {

  private final TransactionTemplate transaction;

  // EntityManager compartilhado: dentro de uma transação ele usa a mesma conexão da transação.
  // Por isso o set_config vale para todas as queries seguintes (JPA ou nativas).
  @PersistenceContext private EntityManager entityManager;

  public AccountScope(PlatformTransactionManager transactionManager) {
    this.transaction = new TransactionTemplate(transactionManager);
  }

  /** Executa {@code work} na transação da conta e devolve o resultado. */
  public <T> T call(UUID accountId, Supplier<T> work) {
    Objects.requireNonNull(accountId, "accountId é obrigatório");
    Objects.requireNonNull(work, "work é obrigatório");

    // Trava de segurança: se já existe uma transação, o TransactionTemplate "entraria" nela
    // e trocaria o contexto no meio do caminho. Preferimos falhar alto a vazar dados.
    if (TransactionSynchronizationManager.isActualTransactionActive()) {
      throw new IllegalStateException(
          "AccountScope não pode ser aberto dentro de outra transação (contexto de conta ambíguo)");
    }

    return transaction.execute(
        status -> {
          entityManager
              .createNativeQuery("select set_config('app.account_id', :id, true)")
              .setParameter("id", accountId.toString())
              .getSingleResult();
          return work.get();
        });
  }

  /** Versão sem retorno. */
  public void run(UUID accountId, Runnable work) {
    call(
        accountId,
        () -> {
          work.run();
          return null;
        });
  }
}
