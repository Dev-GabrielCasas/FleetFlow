package com.fleetflow.identity.internal.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Impede o uso do sistema "pela metade". Fica num filtro, e não em cada controller, para que
 * telas futuras já nasçam protegidas.
 *
 * <ul>
 *   <li>senha aceita mas código pendente: só a tela do código (e sair);
 *   <li>perfil que exige MFA e ainda não configurou: só a configuração (e sair).
 * </ul>
 */
class MfaGateFilter extends OncePerRequestFilter {

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String path = request.getServletPath();
    AuthenticatedUser user = SessionUser.current().orElse(null);

    if (user != null && user.mfaPending() && !isCommon(path) && !path.equals("/login/mfa")) {
      response.sendRedirect(request.getContextPath() + "/login/mfa");
      return;
    }
    if (user != null
        && !user.mfaPending()
        && user.mfaSetupRequired()
        && !isCommon(path)
        && !path.startsWith("/conta/mfa")) {
      response.sendRedirect(request.getContextPath() + "/conta/mfa/configurar");
      return;
    }
    chain.doFilter(request, response);
  }

  private static boolean isCommon(String path) {
    return path.equals("/logout")
        || path.equals("/error")
        || path.startsWith("/css/")
        || path.startsWith("/js/")
        || path.startsWith("/img/");
  }
}
