package com.fleetflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.UserSummary;
import com.fleetflow.support.IdentityTestSupport;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/** Telas de gestão de usuários ponta a ponta (MFA obrigatório desligado: foco é a gestão). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "fleetflow.login.max-failures-per-ip=10000",
      "fleetflow.mfa.enforce-for-managers=false"
    })
class WebUsersTest extends IdentityTestSupport {

  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"");
  private static final Pattern PASSWORD =
      Pattern.compile("id=\"temp-password\"[^>]*>([^<]+)<");

  @Value("${local.server.port}")
  int port;

  private static HttpClient browser() {
    return HttpClient.newBuilder()
        .cookieHandler(new CookieManager())
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
  }

  private HttpResponse<String> get(HttpClient c, String path) throws IOException, InterruptedException {
    return c.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(HttpClient c, String path, Map<String, String> form)
      throws IOException, InterruptedException {
    String body =
        form.entrySet().stream()
            .map(
                e ->
                    URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                        + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
    return c.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static String csrfIn(String html) {
    Matcher m = CSRF.matcher(html);
    assertThat(m.find()).as("formulário sem token CSRF").isTrue();
    return m.group(1);
  }

  /** Abre uma página (pega o CSRF dela) e envia o formulário. */
  private HttpResponse<String> submit(HttpClient c, String formPage, String action, Map<String, String> fields)
      throws IOException, InterruptedException {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("_csrf", csrfIn(get(c, formPage).body()));
    form.putAll(fields);
    return post(c, action, form);
  }

  private void login(HttpClient c, String login, String password) throws Exception {
    submit(c, "/login", "/login", Map.of("login", login, "password", password));
  }

  @Test
  @DisplayName("admin cria operador pela tela; operador não acessa a tela; desativar derruba a sessão")
  void adminManagesOperators() throws Exception {
    AccountSummary account = newAccount("equipe");
    String email = "darlan-" + suffix() + "@equipe.com.br";
    UserSummary admin = identityService.createWithEmail(account.id(), Role.ADMIN, email, STRONG_PASSWORD);
    identityService.markEmailVerified(account.id(), admin.id());

    HttpClient adminBrowser = browser();
    login(adminBrowser, email, STRONG_PASSWORD);
    assertThat(get(adminBrowser, "/app/usuarios").statusCode()).isEqualTo(200);

    // Cria o operador: a senha provisória aparece uma vez, junto com o login completo.
    HttpResponse<String> created =
        submit(
            adminBrowser,
            "/app/usuarios/novo",
            "/app/usuarios/operadores",
            Map.of("username", "zeca", "fullName", "José Carlos"));
    assertThat(created.statusCode()).isEqualTo(200);
    assertThat(created.body()).contains("zeca@" + account.slug());
    Matcher m = PASSWORD.matcher(created.body());
    assertThat(m.find()).isTrue();
    String temporary = m.group(1).trim();

    // A lista mostra o operador.
    assertThat(get(adminBrowser, "/app/usuarios").body()).contains("José Carlos");

    // O operador entra, troca a senha provisória e NÃO acessa a gestão de usuários (403).
    String newPassword = "Escavadeira-Nova-" + suffix();
    HttpClient operatorBrowser = browser();
    String login = "zeca@" + account.slug();
    login(operatorBrowser, login, temporary);
    submit(
        operatorBrowser,
        "/conta/senha",
        "/conta/senha",
        Map.of(
            "currentPassword", temporary,
            "newPassword", newPassword,
            "newPasswordConfirm", newPassword));
    login(operatorBrowser, login, newPassword);
    assertThat(get(operatorBrowser, "/app").statusCode()).isEqualTo(200);
    assertThat(get(operatorBrowser, "/app/usuarios").statusCode()).isEqualTo(403);
    assertThat(get(operatorBrowser, "/app/usuarios/novo").statusCode()).isEqualTo(403);

    // Desativar pela tela derruba a sessão aberta do operador na hora.
    String operatorId =
        identityService.findForLogin(login).orElseThrow().userId().toString();
    HttpResponse<String> off =
        submit(
            adminBrowser,
            "/app/usuarios",
            "/app/usuarios/" + operatorId + "/desativar",
            Map.of());
    assertThat(off.statusCode()).isEqualTo(302);
    assertThat(get(operatorBrowser, "/app").statusCode()).isEqualTo(302);
    login(operatorBrowser, login, newPassword);
    assertThat(get(operatorBrowser, "/app").statusCode()).as("inativo não entra").isEqualTo(302);
  }
}
