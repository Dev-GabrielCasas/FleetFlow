package com.fleetflow.identity;

import com.fleetflow.identity.internal.AppUser;
import com.fleetflow.identity.internal.AppUserRepository;
import com.fleetflow.identity.internal.PasswordHasher;
import com.fleetflow.identity.internal.TemporaryPasswordGenerator;
import com.fleetflow.shared.db.AccountScope;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Gestão de usuários pelo administrador da empresa (RF-07, RF-20).
 *
 * <ul>
 *   <li>TODO método começa por {@code requirePermission(USER_MANAGE)}: quem decide é o serviço, não
 *       o controller. O accountId vem da sessão, nunca de um parâmetro, e o RLS garante que um
 *       administrador nunca enxerga usuário de outra empresa (id de outra conta = "não encontrado").
 *   <li>Desativar e redefinir senha/MFA encerram as sessões abertas do usuário na hora.
 *   <li>O administrador não age sobre si mesmo (desativar, redefinir MFA): evita trancar a empresa
 *       fora do próprio sistema.
 *   <li>Senha só é redefinida para OPERADOR. Administrador e gestor usam "Esqueci minha senha"
 *       (link por e-mail), assim ninguém além do dono do e-mail define a senha deles.
 * </ul>
 */
@Service
public class UserAdminService {

  private static final int MAX_NAME = 80;

  private final AccessControl access;
  private final AccountScope scope;
  private final AppUserRepository users;
  private final IdentityService identity;
  private final MfaService mfa;
  private final SessionRevoker sessions;
  private final PasswordHasher hasher;

  public UserAdminService(
      AccessControl access,
      AccountScope scope,
      AppUserRepository users,
      IdentityService identity,
      MfaService mfa,
      SessionRevoker sessions,
      PasswordHasher hasher) {
    this.access = access;
    this.scope = scope;
    this.users = users;
    this.identity = identity;
    this.mfa = mfa;
    this.sessions = sessions;
    this.hasher = hasher;
  }

  /** Todos os usuários da empresa: ativos primeiro, depois por perfil e nome. */
  public List<ManagedUser> list() {
    CurrentUser caller = access.requirePermission(Permission.USER_MANAGE);
    return scope.call(
        caller.accountId(),
        () ->
            users.findAll().stream()
                .map(u -> new ManagedUser(IdentityService.toSummary(u), u.isMfaEnabled()))
                .sorted(
                    Comparator.comparing((ManagedUser m) -> !m.user().active())
                        .thenComparing(m -> m.user().role())
                        .thenComparing(m -> label(m.user()), String.CASE_INSENSITIVE_ORDER))
                .toList());
  }

  /** Cria o operador com senha provisória gerada pelo sistema (mostrada uma única vez). */
  public CreatedOperator createOperator(String username, String fullName) {
    CurrentUser caller = access.requirePermission(Permission.USER_MANAGE);
    String name = fullName == null ? "" : fullName.trim();
    if (name.isEmpty() || name.length() > MAX_NAME) {
      throw new UserManagementException(UserManagementException.INVALID_NAME);
    }
    return identity.createOperator(caller.accountId(), username, name);
  }

  /** Bloqueia o acesso e derruba as sessões abertas. Não apaga nada. */
  public void deactivate(UUID userId) {
    CurrentUser caller = access.requirePermission(Permission.USER_MANAGE);
    rejectSelf(caller, userId);
    scope.run(caller.accountId(), () -> load(userId).deactivate());
    sessions.revokeAllOf(userId);
  }

  public void activate(UUID userId) {
    CurrentUser caller = access.requirePermission(Permission.USER_MANAGE);
    scope.run(caller.accountId(), () -> load(userId).activate());
  }

  /**
   * Gera nova senha provisória para um OPERADOR (esqueceu a senha). Troca obrigatória no próximo
   * acesso e sessões abertas encerradas.
   *
   * @return a senha provisória em texto: única vez em que existe assim
   */
  public String resetOperatorPassword(UUID userId) {
    CurrentUser caller = access.requirePermission(Permission.USER_MANAGE);
    Role role = scope.call(caller.accountId(), () -> load(userId).getRole());
    if (role != Role.OPERATOR) {
      throw new UserManagementException(UserManagementException.OPERATOR_ONLY);
    }
    String temporary = TemporaryPasswordGenerator.generate();
    String hash = hasher.hash(temporary); // CPU pesada: fora da transação
    scope.run(caller.accountId(), () -> load(userId).replacePassword(hash, true));
    sessions.revokeAllOf(userId);
    return temporary;
  }

  /**
   * Remove o MFA de quem perdeu o celular e os códigos de recuperação. Quem é administrador ou
   * gestor configura de novo no próximo acesso (é obrigatório).
   */
  public void resetMfa(UUID userId) {
    CurrentUser caller = access.requirePermission(Permission.USER_MANAGE);
    rejectSelf(caller, userId);
    scope.run(caller.accountId(), () -> load(userId)); // confirma que é desta empresa
    mfa.clear(caller.accountId(), userId);
    sessions.revokeAllOf(userId);
  }

  // ---------------------------------------------------------------------------------------------

  /** Só chamar dentro de um AccountScope: o RLS faz "de outra empresa" virar "não encontrado". */
  private AppUser load(UUID userId) {
    return users
        .findById(userId)
        .orElseThrow(() -> new UserManagementException(UserManagementException.NOT_FOUND));
  }

  private static void rejectSelf(CurrentUser caller, UUID userId) {
    if (caller.userId().equals(userId)) {
      throw new UserManagementException(UserManagementException.SELF);
    }
  }

  private static String label(UserSummary u) {
    if (u.fullName() != null) {
      return u.fullName();
    }
    return u.email() != null ? u.email() : u.username();
  }
}
