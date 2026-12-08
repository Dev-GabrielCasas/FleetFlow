package com.fleetflow.shared.ratelimit;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Limitador de tentativas por "janela fixa", guardado no Postgres (sem Redis).
 *
 * <p>Uso típico: {@code if (!limiter.tryAcquire("login:ip:" + ip, 10, Duration.ofMinutes(15)))}
 * responder "muitas tentativas".
 *
 * <p>Detalhes que importam:
 *
 * <ul>
 *   <li>Atômico: um único INSERT ... ON CONFLICT DO UPDATE, sem corrida entre requisições.
 *   <li>Roda numa transação PRÓPRIA (REQUIRES_NEW): a tentativa conta mesmo que a operação que
 *       estamos protegendo falhe e faça rollback. Sem isso, o atacante "apagaria" o próprio rastro.
 *   <li>Janela fixa é simples e suficiente para o MVP; o atacante pode concentrar até 2x o limite
 *       na virada da janela. Se virar problema, trocamos por janela deslizante.
 * </ul>
 */
@Component
public class RateLimiter {

  private static final String UPSERT =
      """
      insert into auth_rate_limit as r (bucket, attempts, window_start)
      values (?, 1, now())
      on conflict (bucket) do update set
        attempts = case when r.window_start <= now() - make_interval(secs => ?)
                         then 1 else r.attempts + 1 end,
        window_start = case when r.window_start <= now() - make_interval(secs => ?)
                         then now() else r.window_start end
      returning attempts
      """;

  private final JdbcTemplate jdbc;
  private final TransactionTemplate newTransaction;

  public RateLimiter(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
    this.jdbc = jdbc;
    this.newTransaction = new TransactionTemplate(transactionManager);
    this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  /**
   * Registra uma tentativa e diz se ela é permitida.
   *
   * @return true se esta tentativa está dentro do limite; false se o limite já foi excedido
   */
  public boolean tryAcquire(String bucket, int maxAttempts, Duration window) {
    return increment(bucket, window) <= maxAttempts;
  }

  /**
   * Registra uma FALHA (ex.: senha errada) sem decidir nada. Par de {@link #isBlocked}: o login
   * consulta isBlocked antes de conferir a senha e só conta as falhas de verdade, para que
   * acertar a senha não consuma o limite.
   */
  public void recordFailure(String bucket, Duration window) {
    increment(bucket, window);
  }

  /**
   * Diz se o limite já foi atingido, SEM contar uma tentativa nova. A janela começa na primeira
   * falha, então o bloqueio dura até o fim dela.
   */
  public boolean isBlocked(String bucket, int maxAttempts, Duration window) {
    Integer attempts =
        jdbc.queryForObject(
            "select coalesce(max(attempts), 0) from auth_rate_limit "
                + "where bucket = ? and window_start > now() - make_interval(secs => ?)",
            Integer.class,
            bucket,
            window.toMillis() / 1000.0);
    return attempts != null && attempts >= maxAttempts;
  }

  private int increment(String bucket, Duration window) {
    double seconds = window.toMillis() / 1000.0;
    Integer attempts =
        newTransaction.execute(
            status -> jdbc.queryForObject(UPSERT, Integer.class, bucket, seconds, seconds));
    // Se por algum motivo não houver resposta, tratamos como "estourou": falha fechada.
    return attempts == null ? Integer.MAX_VALUE : attempts;
  }

  /** Zera o contador (ex.: depois de um login bem-sucedido). */
  public void reset(String bucket) {
    newTransaction.executeWithoutResult(
        status -> jdbc.update("delete from auth_rate_limit where bucket = ?", bucket));
  }
}
