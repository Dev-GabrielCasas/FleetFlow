package com.fleetflow.identity;

import com.fleetflow.identity.internal.AppUser;
import com.fleetflow.identity.internal.AppUserRepository;
import com.fleetflow.identity.internal.LoginLookup;
import com.fleetflow.identity.internal.PasswordHasher;
import com.fleetflow.identity.internal.PasswordPolicy;
import com.fleetflow.identity.internal.TemporaryPasswordGenerator;
import com.fleetflow.shared.db.AccountScope;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Porta pública do módulo "identity" (usuários, senhas e busca de login).
 *
 * <p>Ainda não há checagem de permissão ("só o ADMIN cria usuários", RF-07): ela entra junto com o
 * login, quando existir um usuário autenticado. Por enquanto os métodos recebem o accountId
 * explicitamente.
 */
@Service
public class IdentityService {

  // E-mail de admin/gestor PRECISA ter ponto no domínio: é isso que o distingue do login do
  // operador (usuario@slug, onde o slug não tem ponto). Ver ADR-016.
  private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s.]+(\\.[^@\\s.]+)+$");
  private static final Pattern USERNAME = Pattern.compile("^[a-z0-9][a-z0-9._-]{1,28}[a-z0-9]$");

  private final AccountScope scope;
  private final AppUserRepository users;
  private final PasswordHasher hasher;
  private final LoginLookup loginLookup;

  public IdentityService(
      AccountScope scope, AppUserRepository users, PasswordHasher hasher, LoginLookup loginLookup) {
    this.scope = scope;
    this.users = users;
    this.hasher = hasher;
    this.loginLookup = loginLookup;
  }

  /** Cria administrador ou gestor. O e-mail fica pendente até ser confirmado. */
  public UserSummary createWithEmail(UUID accountId, Role role, String email, String rawPassword) {
    if (role == Role.OPERATOR) {
      throw new IllegalArgumentException("Operador não tem e-mail: use createOperator");
    }
    String normalized = normalizeEmail(email);
    PasswordPolicy.validate(rawPassword, normalized);

    // O hash é calculado ANTES de abrir a transação: é CPU pesada e não devemos segurar uma
    // conexão do banco enquanto isso.
    String hash = hasher.hash(rawPassword);
    return save(accountId, AppUser.withEmail(accountId, role, normalized, hash));
  }

  /** Cria um operador com senha provisória gerada pelo sistema (troca obrigatória no 1º login). */
  public CreatedOperator createOperator(UUID accountId, String username) {
    String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    if (!USERNAME.matcher(normalized).matches()) {
      throw new IllegalArgumentException(
          "Usuário inválido: use 3 a 30 caracteres entre letras minúsculas, números, ponto, hífen e _");
    }
    String temporaryPassword = TemporaryPasswordGenerator.generate();
    String hash = hasher.hash(temporaryPassword);
    UserSummary created = save(accountId, AppUser.operator(accountId, normalized, hash));
    return new CreatedOperator(created, temporaryPassword);
  }

  /**
   * Acha quem é o dono de um login digitado: e-mail (admin/gestor) ou usuario@slug (operador).
   * Não confere a senha: quem chama usa {@link #passwordMatches}.
   */
  public Optional<LoginCandidate> findForLogin(String login) {
    String normalized = login == null ? "" : login.trim().toLowerCase(Locale.ROOT);
    int at = normalized.lastIndexOf('@');
    if (at <= 0 || at == normalized.length() - 1) {
      return Optional.empty();
    }
    String domain = normalized.substring(at + 1);
    if (domain.contains(".")) {
      return loginLookup.byEmail(normalized);
    }
    return loginLookup.byUsername(normalized.substring(0, at), domain);
  }

  public boolean passwordMatches(String rawPassword, String passwordHash) {
    return rawPassword != null && hasher.matches(rawPassword, passwordHash);
  }

  /** Marca o e-mail como confirmado (usado ao consumir o token de confirmação). */
  public void markEmailVerified(UUID accountId, UUID userId) {
    scope.run(
        accountId,
        () ->
            users
                .findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado"))
                // Não precisa de save(): a entidade é "gerenciada" dentro da transação e o
                // Hibernate grava a alteração no commit (dirty checking).
                .markEmailVerified(Instant.now()));
  }

  private UserSummary save(UUID accountId, AppUser user) {
    try {
      return scope.call(accountId, () -> toSummary(users.saveAndFlush(user)));
    } catch (DataIntegrityViolationException e) {
      // Cada perfil tem uma única chave de login: operador = usuário, demais = e-mail.
      if (user.getRole() == Role.OPERATOR) {
        throw new UsernameAlreadyUsedException();
      }
      throw new EmailAlreadyUsedException();
    }
  }

  private static String normalizeEmail(String email) {
    String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    if (normalized.length() > 254 || !EMAIL.matcher(normalized).matches()) {
      throw new IllegalArgumentException("E-mail inválido");
    }
    return normalized;
  }

  private static UserSummary toSummary(AppUser u) {
    return new UserSummary(
        u.getId(),
        u.getAccountId(),
        u.getRole(),
        u.getEmail(),
        u.getUsername(),
        u.isActive(),
        u.isEmailVerified(),
        u.isMustChangePassword());
  }
}
