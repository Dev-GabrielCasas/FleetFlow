package com.fleetflow.shared.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Segurança web mínima desta etapa (o login completo chega no próximo PR).
 *
 * <p>O que já vale:
 *
 * <ul>
 *   <li>CSRF ligado (padrão do Spring Security): todo POST precisa do token que o Thymeleaf
 *       coloca sozinho nos formulários.
 *   <li>Cabeçalhos de segurança, incluindo uma Content-Security-Policy restritiva: sem scripts nem
 *       estilos inline. Por isso as telas usam só arquivos estáticos (css/js em /static).
 *   <li>Lista de permissões: só as rotas públicas abaixo são acessíveis; todo o resto é negado até
 *       existir login. Esquecer de liberar uma rota dá 403, nunca uma brecha.
 * </ul>
 */
@Configuration
public class SecurityConfig {

  // Sem 'unsafe-inline'. Se um dia precisarmos de script/estilo inline, usamos nonce, nunca isso.
  static final String CONTENT_SECURITY_POLICY =
      "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
          + "font-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; "
          + "frame-ancestors 'none'";

  @Bean
  SecurityFilterChain webSecurity(HttpSecurity http) throws Exception {
    http.authorizeHttpRequests(
            auth ->
                auth.requestMatchers(
                        "/",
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
                    .anyRequest()
                    .denyAll())
        .headers(
            headers ->
                headers
                    .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                    // O link de confirmação carrega um token na URL: nunca vaza via Referer.
                    .referrerPolicy(ref -> ref.policy(ReferrerPolicy.NO_REFERRER)));
    return http.build();
  }

  /**
   * Ainda não há usuários autenticáveis. Declarar este bean evita que o Spring Boot crie um usuário
   * "user" com senha aleatória impressa no log. O PR do login o substitui.
   */
  @Bean
  UserDetailsService noUsersYet() {
    return new InMemoryUserDetailsManager();
  }
}
