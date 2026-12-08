package com.fleetflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.CreatedOperator;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.SessionRevoker;
import com.fleetflow.identity.UserSummary;
import com.fleetflow.shared.db.AccountScope;
import com.fleetflow.support.IdentityTestSupport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Login ponta a ponta pela rede (servidor real + cliente "de navegador" com cookie de sessão).
 * Cobre: login de admin e operador, mensagens genéricas, bloqueio por tentativas, troca de senha
 * obrigatória do operador, encerramento de sessões e logout.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // Os testes chegam todos do mesmo IP (127.0.0.1): sobe o limite por IP para não interferir.
    // O limite por usuário (5) continua valendo e é o que o teste de bloqueio exercita.
    properties = {
      "fleetflow.login.max-failures-per-ip=10000",
      // Estes testes cobrem o login por senha; o MFA tem a sua própria classe (WebMfaTest).
      "fleetflow.mfa.enforce-for-managers=false"
    })
class WebLoginTest extends IdentityTestSupport {

  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"");

  @Value("${local.server.port}")
  int port;

  @Autowired SessionRevoker sessionRevoker;
  @Autowired AccountScope scope;
  @PersistenceContext EntityManager em; // usa a transação aberta pelo AccountScope

  HttpClient client;

  @BeforeEach
  void newBrowser() {
    client = newClient();
  }

  private static HttpClient newClient() {
    return HttpClient.newBuilder()
        .cookieHandler(new CookieManager())
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
  }

  // ---- helpers -------------------------------------------------------------------------------

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String path, Map<String, String> form)
      throws IOException, InterruptedException {
    String body =
        form.entrySet().stream()
            .map(
                e ->
                    URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                        + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static String csrfIn(String html) {
    Matcher matcher = CSRF.matcher(html);
    assertThat(matcher.find()).as("formulário sem token CSRF").isTrue();
    return matcher.group(1);
  }

  private static String location(HttpResponse<?> response) {
    return response.headers().firstValue("Location").orElse("");
  }

  /** Abre o /login (pega o CSRF) e envia o formulário. */
  private HttpResponse<String> login(String login, String password)
      throws IOException, InterruptedException {
    String csrf = csrfIn(get("/login").body());
    Map<String, String> form = new LinkedHashMap<>();
    form.put("_csrf", csrf);
    form.put("login", login);
    form.put("password", password);
    return post("/login", form);
  }

  private UserSummary confirmedAdmin(AccountSummary account, String email) {
    UserSummary admin =
        identityService.createWithEmail(account.id(), Role.ADMIN, email, STRONG_PASSWORD);
    identityService.markEmailVerified(account.id(), admin.id());
    return admin;
  }

  // ---- testes --------------------------------------------------------------------------------

  @Test
  @DisplayName("área interna sem login manda para a tela de entrada")
  void protectedAreaRequiresLogin() throws Exception {
    HttpResponse<String> response = get("/app");

    assertThat(response.statusCode()).isEqualTo(302);
    assertThat(location(response)).endsWith("/login");
  }

  @Test
  @DisplayName("rotas não listadas continuam negadas")
  void unknownRoutesAreDenied() throws Exception {
    assertThat(get("/qualquer-coisa").statusCode()).isIn(302, 403);
  }

  @Test
  @DisplayName("admin com e-mail confirmado entra e vê a página inicial")
  void adminCanLogIn() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "dono-" + suffix() + "@login.com.br";
    confirmedAdmin(account, email);

    HttpResponse<String> response = login(email, STRONG_PASSWORD);

    assertThat(response.statusCode()).isEqualTo(302);
    assertThat(location(response)).contains("/app");
    HttpResponse<String> home = get("/app");
    assertThat(home.statusCode()).isEqualTo(200);
    assertThat(home.body()).contains("Administrador");
    // O cookie de sessão não pode ser lido por scripts.
    assertThat(response.headers().allValues("Set-Cookie")).anyMatch(c -> c.contains("HttpOnly"));
  }

  @Test
  @DisplayName("senha errada e login inexistente dão exatamente a mesma resposta")
  void wrongPasswordAndUnknownLoginLookTheSame() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "dono-" + suffix() + "@login.com.br";
    confirmedAdmin(account, email);

    HttpResponse<String> wrongPassword = login(email, "senha-errada-123");
    HttpResponse<String> unknownLogin = login("naoexiste-" + suffix() + "@login.com.br", "senha-errada-123");

    assertThat(location(wrongPassword)).endsWith("/login?error=invalid");
    assertThat(location(unknownLogin)).isEqualTo(location(wrongPassword));
  }

  @Test
  @DisplayName("e-mail não confirmado: quem acerta a senha é avisado; ninguém entra")
  void unconfirmedEmailCannotLogIn() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "novo-" + suffix() + "@login.com.br";
    identityService.createWithEmail(account.id(), Role.ADMIN, email, STRONG_PASSWORD);

    HttpResponse<String> response = login(email, STRONG_PASSWORD);

    assertThat(location(response)).endsWith("/login?error=unconfirmed");
    assertThat(get("/app").statusCode()).isEqualTo(302);
  }

  @Test
  @DisplayName("usuário desativado não entra, com a mesma mensagem genérica")
  void inactiveUserCannotLogIn() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "saiu-" + suffix() + "@login.com.br";
    UserSummary user = confirmedAdmin(account, email);
    scope.run(
        account.id(),
        () ->
            em.createNativeQuery("update app_user set active = false where id = :id")
                .setParameter("id", user.id())
                .executeUpdate());

    HttpResponse<String> response = login(email, STRONG_PASSWORD);

    assertThat(location(response)).endsWith("/login?error=invalid");
  }

  @Test
  @DisplayName("após 5 senhas erradas o login fica bloqueado, até com a senha certa")
  void locksAfterRepeatedFailures() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "alvo-" + suffix() + "@login.com.br";
    confirmedAdmin(account, email);

    for (int i = 0; i < 5; i++) {
      assertThat(location(login(email, "errada-" + i + "-xxxxx"))).endsWith("/login?error=invalid");
    }

    assertThat(location(login(email, STRONG_PASSWORD))).endsWith("/login?error=locked");
    assertThat(get("/app").statusCode()).isEqualTo(302);
  }

  @Test
  @DisplayName("login certo zera as falhas anteriores")
  void successResetsFailures() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "ok-" + suffix() + "@login.com.br";
    confirmedAdmin(account, email);

    for (int i = 0; i < 4; i++) {
      login(email, "errada-" + i + "-xxxxx");
    }
    assertThat(location(login(email, STRONG_PASSWORD))).contains("/app");

    client = newClient(); // outro navegador
    for (int i = 0; i < 4; i++) {
      assertThat(location(login(email, "errada-" + i + "-xxxxx"))).endsWith("/login?error=invalid");
    }
  }

  @Test
  @DisplayName("operador entra com usuario@codigo, é forçado a trocar a senha provisória e então usa o sistema")
  void operatorMustChangeTemporaryPassword() throws Exception {
    AccountSummary account = newAccount("frota");
    CreatedOperator created = identityService.createOperator(account.id(), "joao");
    String login = "joao@" + account.slug();

    HttpResponse<String> response = login(login, created.temporaryPassword());
    assertThat(location(response)).contains("/app");

    // Qualquer tela interna redireciona para a troca de senha.
    HttpResponse<String> blocked = get("/app");
    assertThat(blocked.statusCode()).isEqualTo(302);
    assertThat(location(blocked)).endsWith("/conta/senha");

    String newPassword = "Escavadeira-Nova-" + suffix();
    String csrf = csrfIn(get("/conta/senha").body());
    Map<String, String> form = new LinkedHashMap<>();
    form.put("_csrf", csrf);
    form.put("currentPassword", created.temporaryPassword());
    form.put("newPassword", newPassword);
    form.put("newPasswordConfirm", newPassword);
    HttpResponse<String> changed = post("/conta/senha", form);
    assertThat(location(changed)).endsWith("/login?changed");

    // A sessão antiga foi encerrada; a senha provisória não vale mais; a nova vale e não pede troca.
    assertThat(get("/app").statusCode()).isEqualTo(302);
    assertThat(location(login(login, created.temporaryPassword()))).endsWith("/login?error=invalid");
    assertThat(location(login(login, newPassword))).contains("/app");
    assertThat(get("/app").statusCode()).isEqualTo(200);
  }

  @Test
  @DisplayName("troca de senha com a senha atual errada ou nova fraca é recusada")
  void passwordChangeIsValidated() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "troca-" + suffix() + "@login.com.br";
    confirmedAdmin(account, email);
    login(email, STRONG_PASSWORD);

    String csrf = csrfIn(get("/conta/senha").body());
    Map<String, String> form = new LinkedHashMap<>();
    form.put("_csrf", csrf);
    form.put("currentPassword", "nao-e-essa-senha");
    form.put("newPassword", "Outra-Senha-Forte-77");
    form.put("newPasswordConfirm", "Outra-Senha-Forte-77");
    assertThat(post("/conta/senha", form).body()).contains("A senha atual não confere");

    form.put("currentPassword", STRONG_PASSWORD);
    form.put("newPassword", "curta");
    form.put("newPasswordConfirm", "curta");
    HttpResponse<String> weak = post("/conta/senha", form);
    assertThat(weak.statusCode()).isEqualTo(200);
    assertThat(weak.body()).contains("pelo menos 10 caracteres");
    assertThat(get("/app").statusCode()).as("continua logado").isEqualTo(200);
  }

  @Test
  @DisplayName("encerrar as sessões do usuário derruba o acesso na próxima requisição")
  void revokingSessionsLogsTheUserOut() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "revoga-" + suffix() + "@login.com.br";
    UserSummary admin = confirmedAdmin(account, email);
    login(email, STRONG_PASSWORD);
    assertThat(get("/app").statusCode()).isEqualTo(200);

    int revoked = sessionRevoker.revokeAllOf(admin.id());

    assertThat(revoked).isGreaterThanOrEqualTo(1);
    HttpResponse<String> after = get("/app");
    assertThat(after.statusCode()).isEqualTo(302);
    assertThat(location(after)).endsWith("/login");
  }

  @Test
  @DisplayName("sair encerra a sessão")
  void logoutEndsTheSession() throws Exception {
    AccountSummary account = newAccount("login");
    String email = "sair-" + suffix() + "@login.com.br";
    confirmedAdmin(account, email);
    login(email, STRONG_PASSWORD);

    String csrf = csrfIn(get("/app").body());
    HttpResponse<String> out = post("/logout", Map.of("_csrf", csrf));

    assertThat(out.statusCode()).isEqualTo(302);
    assertThat(location(out)).endsWith("/login?logout");
    assertThat(get("/app").statusCode()).isEqualTo(302);
  }

  @Test
  @DisplayName("POST sem token CSRF é recusado")
  void loginWithoutCsrfIsRejected() throws Exception {
    HttpResponse<String> response = post("/login", Map.of("login", "a@b.com", "password", "x"));

    assertThat(response.statusCode()).isEqualTo(403);
  }
}
