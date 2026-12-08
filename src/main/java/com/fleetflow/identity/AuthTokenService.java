package com.fleetflow.identity;

import com.fleetflow.shared.security.Sha256;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tokens de uso único enviados por e-mail (confirmação de cadastro e recuperação de senha).
 *
 * <ul>
 *   <li>O token em si é aleatório (256 bits) e só vai para o e-mail do usuário.
 *   <li>No banco guardamos apenas o hash SHA-256. Se o banco vazar, os links não funcionam.
 *   <li>Cada token vale uma vez e tem prazo. Emitir um novo invalida os anteriores do mesmo tipo.
 * </ul>
 *
 * <p>Usa as tabelas auth_* (sem RLS), porque o clique no link acontece antes de sabermos a conta.
 */
@Service
public class AuthTokenService {

  private static final SecureRandom RANDOM = new SecureRandom();

  private final JdbcTemplate jdbc;

  public AuthTokenService(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** Gera um token novo e devolve o valor em claro, que deve ir só para o e-mail do usuário. */
  @Transactional
  public String issue(UUID accountId, UUID userId, TokenPurpose purpose, Duration validFor) {
    // Invalida pendentes do mesmo tipo: só o link mais recente funciona.
    jdbc.update(
        "update auth_email_token set used_at = now() "
            + "where user_id = ? and purpose = ? and used_at is null",
        userId,
        purpose.name());

    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

    jdbc.update(
        "insert into auth_email_token (id, token_hash, purpose, user_id, account_id, expires_at) "
            + "values (?, ?, ?, ?, ?, now() + make_interval(secs => ?))",
        UUID.randomUUID(),
        Sha256.hex(rawToken),
        purpose.name(),
        userId,
        accountId,
        validFor.toMillis() / 1000.0);
    return rawToken;
  }

  /**
   * Só olha: o token é válido e de quem? NÃO consome. Serve para mostrar a tela de nova senha e
   * validar a senha antes de gastar o token (senha fraca não pode queimar o link).
   */
  public Optional<TokenOwner> peek(String rawToken, TokenPurpose purpose) {
    if (rawToken == null || rawToken.isBlank()) {
      return Optional.empty();
    }
    return jdbc
        .query(
            "select user_id, account_id from auth_email_token "
                + "where token_hash = ? and purpose = ? and used_at is null and expires_at > now()",
            (rs, rowNum) ->
                new TokenOwner(
                    rs.getObject("user_id", UUID.class), rs.getObject("account_id", UUID.class)),
            Sha256.hex(rawToken),
            purpose.name())
        .stream()
        .findFirst();
  }

  /**
   * Consome o token: se for válido (existe, do tipo certo, não usado e não expirado), marca como
   * usado e devolve o dono. É um único UPDATE atômico, então dois cliques simultâneos no mesmo
   * link nunca passam os dois.
   */
  public Optional<TokenOwner> consume(String rawToken, TokenPurpose purpose) {
    if (rawToken == null || rawToken.isBlank()) {
      return Optional.empty();
    }
    return jdbc
        .query(
            "update auth_email_token set used_at = now() "
                + "where token_hash = ? and purpose = ? and used_at is null and expires_at > now() "
                + "returning user_id, account_id",
            (rs, rowNum) ->
                new TokenOwner(
                    rs.getObject("user_id", UUID.class), rs.getObject("account_id", UUID.class)),
            Sha256.hex(rawToken),
            purpose.name())
        .stream()
        .findFirst();
  }
}
