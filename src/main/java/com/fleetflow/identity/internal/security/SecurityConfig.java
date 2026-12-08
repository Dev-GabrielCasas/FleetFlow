package com.fleetflow.identity.internal.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Segurança web: login, logout, sessão, CSRF e cabeçalhos.
 *
 * <p>Lista de permissões (deny by default):
 *
 * <ul>
 *   <li>rotas públicas listadas abaixo;
 *   <li>{@code /app/**} e {@code /conta/**}: exigem login (convenção: telas internas ficam em /app);
 *   <li>todo o resto: NEGADO. Esquecer de liberar uma rota dá 403, nunca uma brecha.
 * </ul>
 *
 * <p>Sessão: guardada no Postgres (Spring Session JDBC), cookie HttpOnly + SameSite=Lax (+ Secure
 * em produção), id trocado no login (anti session fixation, padrão do Spring Security).
 */
@Configuration
class SecurityConfig {

  // Sem 'unsafe-inline'. Se um dia precisarmos de script/estilo inline, usamos nonce, nunca isso.
  static final String CONTENT_SECURITY_POLICY =
      "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
          + "font-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; "
          + "frame-ancestors 'none'";

  @Bean
  SecurityFilterChain webSecurity(HttpSecurity http, LoginAuthenticationProvider provider)
      throws Exception {
    SavedRequestAwareAuthenticationSuccessHandler onSuccess =
        new SavedRequestAwareAuthenticationSuccessHandler();
    onSuccess.setDefaultTargetUrl("/app");

    // Gerente de autenticação EXPLÍCITO, só com o nosso provider. Se usássemos
    // http.authenticationProvider(provider), o Spring Boot ainda registraria o mesmo bean como
    // "pai" e o provider rodaria DUAS vezes por tentativa (contando 2 falhas e bloqueando cedo).
    http.authenticationManager(new ProviderManager(provider))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(
                        "/",
                        "/login",
                        "/senha/**",
                        "/cadastro",
                        "/cadastro/**",
                        "/termos",
                        "/privacidade",
                        "/css/**",
                        "/js/**",
                        "/img/**",
                        "/error",
                        "/actuator/health")
                    .permitAll()
                    .requestMatchers("/app/**", "/conta/**", "/login/mfa")
                    .authenticated()
                    .anyRequest()
                    .denyAll())
        .formLogin(
            form ->
                form.loginPage("/login")
                    .loginProcessingUrl("/login")
                    .usernameParameter("login")
                    .passwordParameter("password")
                    .successHandler(onSuccess)
                    .failureHandler(failureHandler()))
        .logout(
            logout ->
                logout
                    .logoutUrl("/logout") // só POST, com CSRF
                    .logoutSuccessUrl("/login?logout")
                    .invalidateHttpSession(true)
                    .deleteCookies("SESSION"))
        .addFilterAfter(new MfaGateFilter(), AnonymousAuthenticationFilter.class)
        .addFilterAfter(new MustChangePasswordFilter(), AnonymousAuthenticationFilter.class)
        .headers(
            headers ->
                headers
                    .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                    // O link de confirmação carrega um token na URL: nunca vaza via Referer.
                    .referrerPolicy(ref -> ref.policy(ReferrerPolicy.NO_REFERRER)));
    return http.build();
  }

  /** Volta ao /login com um código simples; o texto da mensagem fica no messages.properties. */
  private static AuthenticationFailureHandler failureHandler() {
    return (request, response, exception) -> {
      String code =
          exception instanceof LockedException
              ? "locked"
              : exception instanceof DisabledException ? "unconfirmed" : "invalid";
      response.sendRedirect(request.getContextPath() + "/login?error=" + code);
    };
  }
}
