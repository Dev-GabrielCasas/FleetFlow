package com.fleetflow.identity.internal.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

/**
 * Acesso ao usuário da sessão, inclusive nos estados "a meio caminho" do login (código pendente,
 * configuração obrigatória). O AccessControl, que é o que os serviços usam, é mais rígido.
 */
public final class SessionUser {

  private static final HttpSessionSecurityContextRepository REPOSITORY =
      new HttpSessionSecurityContextRepository();

  private SessionUser() {}

  public static Optional<AuthenticatedUser> current() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.isAuthenticated()
        && authentication.getPrincipal() instanceof AuthenticatedUser user) {
      return Optional.of(user);
    }
    return Optional.empty();
  }

  /**
   * Troca o usuário da sessão por uma versão atualizada (ex.: código aceito) e GIRA o id da
   * sessão. Girar é a defesa contra "session fixation" sempre que o nível de acesso sobe.
   */
  public static void replace(
      HttpServletRequest request, HttpServletResponse response, AuthenticatedUser updated) {
    Authentication old = SecurityContextHolder.getContext().getAuthentication();
    UsernamePasswordAuthenticationToken next =
        UsernamePasswordAuthenticationToken.authenticated(updated, null, updated.getAuthorities());
    if (old != null) {
      next.setDetails(old.getDetails());
    }
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(next);
    SecurityContextHolder.setContext(context);
    REPOSITORY.saveContext(context, request, response);
    request.changeSessionId();
  }
}
