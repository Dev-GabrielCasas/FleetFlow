package com.fleetflow.identity;

import com.fleetflow.identity.internal.AppUser;
import com.fleetflow.identity.internal.AppUserRepository;
import com.fleetflow.identity.internal.EmailAddresses;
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

  private static final Pattern USERNAME = Pattern.compile("^[a-z0-9][a-z0-9._-]{1,28}[a-z0-9]$");

  private final AccountScope scope;
  private final AppUserRepository users;
  private final PasswordHasher hasher;
  private final LoginLookup loginLookup;

  /**
   * Hash de uma senha que ninguém conhece. Usado quando o login não existe: conferimos a senha
   * digitada contra ele para gastar o mesmo tempo de CPU de um login real. Sem isso, "usuário
   * inexistente" responderia mais rápido que "senha errada" e revelaria quais logins existem.
   */
  private final String dummyHash;

  public IdentityService(
      AccountScope scope, AppUserRepository users, PasswordHasher hasher, LoginLookup loginLookup) {
    this.scope = scope;
    this.users = users;
    this.hasher = hasher;
    this.loginLookup = loginLookup;
    this.dummyHash = hasher.hash(UUID.randomUUID().toString());
  }

  /** Cria administrador ou gestor. O e-mail fica pendente até ser confirmado. */
  public UserSummary createWithEmail(UUID accountId, Role role, String email, String rawPassword) {
    if (role == Role.OPERATOR) {
      throw new IllegalArgumentException("Operador não tem e-mail: use createOperator");
    }
    String normalized = EmailAddresses.normalizeOrNull(email);
    if (normalized == null) {
      throw new IllegalArgumentException("E-mail inválido");
    }
    PasswordPolicy.validate(rawPassword, normalized);

    // O hash é calculado ANTES de abrir a transação: é CPU pesada e não devemos segurar uma
    // conexão do banco enquanto isso.
    String hash = hasher.hash(rawPassword);
    return save(accountId, AppUser.withEmail(accountId, role, normalized, hash));
  }

  /** Cria um operador com senha provisória gerada pelo sistema (troca obrigatória no 1º login). */
  public CreatedOperator createOperator(UUID accountId, String username) {
    return createOperator(accountId, username, null);
  }

  /** Igual ao anterior, com o nome da pessoa (aparece na lista de usuários do administrador). */
  public CreatedOperator createOperator(UUID accountId, String username, String fullName) {
    String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    if (!USERNAME.matcher(normalized).matches()) {
      throw new IllegalArgumentException(
          "Usuário inválido: use 3 a 30 caracteres entre letras minúsculas, números, ponto, hífen e _");
    }
    String temporaryPassword = TemporaryPasswordGenerator.generate();
    String hash = hasher.hash(temporaryPassword);
    UserSummary created = save(accountId, AppUser.operator(accountId, normalized, fullName, hash));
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

  /**
   * Confere login + senha. Devolve o candidato SOMENTE se o login existe e a senha confere; quem
   * chama ainda decide o que fazer com conta inativa ou e-mail não confirmado. O tempo de resposta
   * é parecido nos dois casos de falha (login inexistente e senha errada).
   */
  public Optional<LoginCandidate> authenticate(String login, String rawPassword) {
    Optional<LoginCandidate> candidate = findForLogin(login);
    String hash = candidate.map(LoginCandidate::passwordHash).orElse(dummyHash);
    boolean matches = passwordMatches(rawPassword, hash);
    return matches ? candidate : Optional.empty();
  }

  /**
   * Troca a senha de um usuário que conhece a senha atual (inclusive a provisória do operador).
   *
   * @throws InvalidCurrentPasswordException se a senha atual não confere
   * @throws WeakPasswordException se a nova senha não atende a política
   */
  public void changePassword(
      UUID accountId, UUID userId, String currentPassword, String newPassword) {
    // 1) Lê o que precisamos numa transação curta, com o contexto da conta.
    String[] current =
        scope.call(
            accountId,
            () ->
                users
                    .findById(userId)
                    .map(u -> new String[] {u.getPasswordHash(), u.getEmail(), u.getUsername()})
                    .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado")));
    String currentHash = current[0];
    // 2) Hash é CPU pesada: fora de qualquer transação.
    if (!passwordMatches(currentPassword, currentHash)) {
      throw new InvalidCurrentPasswordException();
    }
    PasswordPolicy.validate(newPassword, current[1], current[2]);
    if (passwordMatches(newPassword, currentHash)) {
      throw new WeakPasswordException("A nova senha deve ser diferente da atual");
    }
    String newHash = hasher.hash(newPassword);
    // 3) Grava (dirty checking, como em markEmailVerified).
    scope.run(accountId, () -> users.findById(userId).orElseThrow().changePassword(newHash));
  }

  /** Busca um usuário da conta. Vazio se não existir (ou for de outra conta). */
  public Optional<UserSummary> findUser(UUID accountId, UUID userId) {
    return scope.call(accountId, () -> users.findById(userId).map(IdentityService::toSummary));
  }

  /**
   * Define uma senha nova SEM pedir a atual: só para fluxos em que quem chama já provou o direito
   * (link de recuperação do e-mail). A política de senha continua valendo.
   */
  public void setPassword(UUID accountId, UUID userId, String newPassword) {
    String[] ids =
        scope.call(
            accountId,
            () ->
                users
                    .findById(userId)
                    .map(u -> new String[] {u.getEmail(), u.getUsername()})
                    .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado")));
    PasswordPolicy.validate(newPassword, ids[0], ids[1]);
    String hash = hasher.hash(newPassword);
    scope.run(accountId, () -> users.findById(userId).orElseThrow().replacePassword(hash, false));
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

  /** Visível ao pacote: o RegistrationService também monta resumos. */
  static UserSummary toSummary(AppUser u) {
    return new UserSummary(
        u.getId(),
        u.getAccountId(),
        u.getRole(),
        u.getEmail(),
        u.getUsername(),
        u.getFullName(),
        u.isActive(),
        u.isEmailVerified(),
        u.isMustChangePassword());
  }
}
