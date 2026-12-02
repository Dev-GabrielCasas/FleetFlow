package com.fleetflow.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.support.IdentityTestSupport;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AuthTokenServiceTest extends IdentityTestSupport {

  @Autowired AuthTokenService tokens;

  AccountSummary account;
  UserSummary admin;

  @BeforeEach
  void setUp() {
    account = newAccount("alfa");
    admin =
        identityService.createWithEmail(
            account.id(), Role.ADMIN, "dono-" + suffix() + "@alfa.com.br", STRONG_PASSWORD);
  }

  private String issue(TokenPurpose purpose, Duration validFor) {
    return tokens.issue(account.id(), admin.id(), purpose, validFor);
  }

  @Test
  @DisplayName("o token vale uma única vez e devolve o dono")
  void tokenWorksOnlyOnce() {
    String token = issue(TokenPurpose.EMAIL_CONFIRMATION, Duration.ofHours(24));

    TokenOwner owner = tokens.consume(token, TokenPurpose.EMAIL_CONFIRMATION).orElseThrow();
    assertThat(owner.userId()).isEqualTo(admin.id());
    assertThat(owner.accountId()).isEqualTo(account.id());

    assertThat(tokens.consume(token, TokenPurpose.EMAIL_CONFIRMATION)).isEmpty();
  }

  @Test
  @DisplayName("token de um tipo não vale para outro")
  void tokenIsBoundToItsPurpose() {
    String token = issue(TokenPurpose.EMAIL_CONFIRMATION, Duration.ofHours(24));

    assertThat(tokens.consume(token, TokenPurpose.PASSWORD_RESET)).isEmpty();
    // e continua válido para o tipo certo
    assertThat(tokens.consume(token, TokenPurpose.EMAIL_CONFIRMATION)).isPresent();
  }

  @Test
  @DisplayName("token expirado, inventado ou vazio não funciona")
  void expiredOrUnknownTokensAreRejected() {
    String expired = issue(TokenPurpose.PASSWORD_RESET, Duration.ofSeconds(-1));

    assertThat(tokens.consume(expired, TokenPurpose.PASSWORD_RESET)).isEmpty();
    assertThat(tokens.consume("token-inventado", TokenPurpose.PASSWORD_RESET)).isEmpty();
    assertThat(tokens.consume("", TokenPurpose.PASSWORD_RESET)).isEmpty();
    assertThat(tokens.consume(null, TokenPurpose.PASSWORD_RESET)).isEmpty();
  }

  @Test
  @DisplayName("emitir um token novo invalida o anterior do mesmo tipo")
  void newTokenInvalidatesThePreviousOne() {
    String first = issue(TokenPurpose.PASSWORD_RESET, Duration.ofMinutes(30));
    String second = issue(TokenPurpose.PASSWORD_RESET, Duration.ofMinutes(30));

    assertThat(tokens.consume(first, TokenPurpose.PASSWORD_RESET)).isEmpty();
    assertThat(tokens.consume(second, TokenPurpose.PASSWORD_RESET)).isPresent();
  }

  @Test
  @DisplayName("o banco guarda só o hash: o token em claro não aparece em lugar nenhum")
  void rawTokenIsNeverStored() {
    String token = issue(TokenPurpose.EMAIL_CONFIRMATION, Duration.ofHours(24));

    Long matches =
        jdbc.queryForObject(
            "select count(*) from auth_email_token where token_hash = ?", Long.class, token);
    assertThat(matches).isZero();
  }
}
