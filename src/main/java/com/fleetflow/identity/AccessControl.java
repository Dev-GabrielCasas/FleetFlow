package com.fleetflow.identity;

import com.fleetflow.identity.internal.security.AuthenticatedUser;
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
        && authentication.getPrincipal() instanceof AuthenticatedUser user) {
      return Optional.of(new CurrentUser(user.userId(), user.accountId(), user.role()));
    }
    return Optional.empty();
  }

  /**
   * Exige usuário autenticado COM a permissão. Devolve o usuário para o chamador usar o accountId.
   *
   * @throws AccessDeniedException sem login ou sem permissão (a camada web responde 403)
   */
  public CurrentUser requirePermission(Permission permission) {
    CurrentUser user = current().orElseThrow(() -> new AccessDeniedException("Não autenticado"));
    if (!Permissions.allows(user.role(), permission)) {
      throw new AccessDeniedException("Sem permissão: " + permission);
    }
    return user;
  }
}
