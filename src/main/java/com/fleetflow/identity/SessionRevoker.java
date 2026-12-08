package com.fleetflow.identity;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Encerra todas as sessões de um usuário. Chamado ao desativar o usuário ou trocar a senha.
 *
 * <p>Por que existe: com sessão em memória/cookie assinado, desativar alguém só valeria quando a
 * sessão expirasse (até 8 h). Como as sessões ficam no Postgres, basta apagar as linhas: a próxima
 * requisição daquele navegador já cai no login. O id do usuário é o principal_name da sessão.
 */
@Component
public class SessionRevoker {

  private final JdbcTemplate jdbc;

  public SessionRevoker(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** @return quantas sessões foram encerradas */
  public int revokeAllOf(UUID userId) {
    // spring_session_attributes some junto (ON DELETE CASCADE).
    return jdbc.update("delete from spring_session where principal_name = ?", userId.toString());
  }
}
