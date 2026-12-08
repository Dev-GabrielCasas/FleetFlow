package com.fleetflow.identity;

import com.fleetflow.identity.internal.security.AuthenticatedUser;
import com.fleetflow.identity.internal.security.SessionUser;
import java.util.Optional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Porta de entrada para "quem sou eu" e "posso fazer isto?". Os serviços de todos os módulos
 * chamam {@link #requirePermission} na primeira linha dos métodos protegidos (defesa em
 * profundidade: mesmo que um controller esqueça a checagem, o serviço barra).
 */
@Component
public class AccessControl {

  /** O usuário autenticado desta requisição, se houver. */
  public Optional<CurrentUser> current() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.isAuthenticated()
        && authentication.getPrincipal() instanceof AuthenticatedUser user
        // Senha aceita mas código do MFA ainda pendente: ainda não é "alguém logado".
        && !user.mfaPending()) {
      return Optional.of(new CurrentUser(user.userId(), user.accountId(), user.role()));
    }
    return Optional.empty();
  }

  /**
   * Como {@link #requirePermission}, mas basta ter UMA das permissões (ex.: listar as máquinas
   * ativas serve a quem gerencia a frota e a quem lança produção).
   */
  public CurrentUser requireAnyPermission(Permission first, Permission... others) {
    CurrentUser user = current().orElseThrow(() -> new AccessDeniedException("Não autenticado"));
    if (SessionUser.current().map(u -> u.mfaSetupRequired() || u.mustChangePassword()).orElse(true)) {
      throw new AccessDeniedException("Conclua as etapas pendentes do acesso");
    }
    if (Permissions.allows(user.role(), first)) {
      return user;
    }
    for (Permission other : others) {
      if (Permissions.allows(user.role(), other)) {
        return user;
      }
    }
    throw new AccessDeniedException("Sem permissão");
  }

  /**
   * Exige usuário autenticado COM a permissão. Devolve o usuário para o chamador usar o accountId.
   *
   * @throws AccessDeniedException sem login ou sem permissão (a camada web responde 403)
   */
  public CurrentUser requirePermission(Permission permission) {
    CurrentUser user = current().orElseThrow(() -> new AccessDeniedException("Não autenticado"));
    // Defesa em profundidade: mesmo que o filtro falhe, quem ainda deve uma etapa (configurar o
    // MFA, trocar a senha provisória) não executa ações protegidas.
    if (SessionUser.current().map(u -> u.mfaSetupRequired() || u.mustChangePassword()).orElse(true)) {
      throw new AccessDeniedException("Conclua as etapas pendentes do acesso");
    }
    if (!Permissions.allows(user.role(), permission)) {
      throw new AccessDeniedException("Sem permissão: " + permission);
    }
    return user;
  }
}
