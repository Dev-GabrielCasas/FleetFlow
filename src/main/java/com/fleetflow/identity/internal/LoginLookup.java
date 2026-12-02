package com.fleetflow.identity.internal;

import com.fleetflow.identity.LoginCandidate;
import com.fleetflow.identity.Role;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

/**
 * Busca de login SEM contexto de conta, através das funções SECURITY DEFINER da migration V2.
 * É o único caminho que enxerga usuários "de fora" de uma conta, e só por chave exata.
 */
@Component
public class LoginLookup {

  private static final RowMapper<LoginCandidate> MAPPER =
      (rs, rowNum) ->
          new LoginCandidate(
              rs.getObject("login_user_id", UUID.class),
              rs.getObject("login_account_id", UUID.class),
              Role.valueOf(rs.getString("login_role")),
              rs.getString("login_password_hash"),
              rs.getBoolean("login_active"),
              rs.getBoolean("login_confirmed"),
              rs.getBoolean("login_must_change_password"));

  private final JdbcTemplate jdbc;

  public LoginLookup(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<LoginCandidate> byEmail(String email) {
    return jdbc.query("select * from find_login_by_email(?)", MAPPER, email).stream().findFirst();
  }

  public Optional<LoginCandidate> byUsername(String username, String slug) {
    return jdbc.query("select * from find_login_by_username(?, ?)", MAPPER, username, slug)
        .stream()
        .findFirst();
  }
}
