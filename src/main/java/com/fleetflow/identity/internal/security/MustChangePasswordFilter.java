package com.fleetflow.identity.internal.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Operador com senha provisória só consegue acessar a tela de troca de senha (e sair). Qualquer
 * outra rota redireciona para ela. Fica num filtro, e não em cada controller, para que telas
 * futuras já nasçam protegidas por esta regra.
 */
class MustChangePasswordFilter extends OncePerRequestFilter {

  static final String CHANGE_PASSWORD_PATH = "/conta/senha";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.getPrincipal() instanceof AuthenticatedUser user
        && user.mustChangePassword()
        && !isAllowedWhileChanging(request.getServletPath())) {
      response.sendRedirect(request.getContextPath() + CHANGE_PASSWORD_PATH);
      return;
    }
    chain.doFilter(request, response);
  }

  private static boolean isAllowedWhileChanging(String path) {
    return path.equals(CHANGE_PASSWORD_PATH)
        || path.equals("/logout")
        || path.equals("/error")
        || path.startsWith("/css/")
        || path.startsWith("/js/")
        || path.startsWith("/img/");
  }
}
