package com.fleetflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.identity.IdentityService;
import com.fleetflow.support.PostgresIntegrationTest;
import com.fleetflow.support.RecordingEmailSender;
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
import java.util.UUID;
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
 * Teste ponta a ponta pela rede, com servidor real e um cliente HTTP "de navegador" (guarda cookie
 * de sessão e envia o token CSRF). Cobre as telas, a segurança web e o fluxo de confirmação.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // Todos os testes daqui chegam do mesmo IP (127.0.0.1): sobe o limite para não interferir.
    properties = "fleetflow.signup.max-per-ip=1000")
class WebRegistrationTest extends PostgresIntegrationTest {

  private static final String PASSWORD = "Trator-Amarelo-2026";
  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"");

  @Value("${local.server.port}")
  int port;

  @Autowired RecordingEmailSender emails;
  @Autowired IdentityService identityService;

  HttpClient client;

  @BeforeEach
  void newBrowser() {
    client =
        HttpClient.newBuilder()
            .cookieHandler(new CookieManager()) // guarda a sessão, como um navegador
            .followRedirects(HttpClient.Redirect.NEVER) // queremos ver o 302
            .build();
  }

  // ---- helpers -------------------------------------------------------------------------------

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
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
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private static String csrfIn(String html) {
    Matcher matcher = CSRF.matcher(html);
    assertThat(matcher.find()).as("formulário sem token CSRF").isTrue();
    return matcher.group(1);
  }

  private static String slugOf(String suffix) {
    return "terra-web-" + suffix;
  }

  private Map<String, String> validForm(String csrf, String suffix, String email) {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("_csrf", csrf);
    form.put("companyName", "Terra Web " + suffix);
    form.put("adminName", "Maria Souza");
    form.put("email", email);
    form.put("password", PASSWORD);
    form.put("passwordConfirm", PASSWORD);
    form.put("acceptTerms", "true");
    return form;
  }

  // ---- testes --------------------------------------------------------------------------------

  @Test
  @DisplayName("fluxo completo: cadastrar, receber o e-mail, confirmar e ver o código da empresa")
  void fullRegistrationFlow() throws Exception {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String email = "web-" + suffix + "@empresa.com.br";

    HttpResponse<String> page = get("/cadastro");
    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.body()).contains("Crie a conta da sua empresa");

    HttpResponse<String> submitted = post("/cadastro", validForm(csrfIn(page.body()), suffix, email));
    assertThat(submitted.statusCode()).isEqualTo(302);
    assertThat(submitted.headers().firstValue("Location").orElseThrow())
        .endsWith("/cadastro/enviado");
    assertThat(get("/cadastro/enviado").body()).contains("Verifique seu e-mail");

    String token = RecordingEmailSender.tokenIn(emails.sentTo(email).getFirst());

    // O link só MOSTRA o botão (não consome o token)...
    HttpResponse<String> confirmPage = get("/cadastro/confirmar?token=" + token);
    assertThat(confirmPage.statusCode()).isEqualTo(200);
    assertThat(identityService.findForLogin(email).orElseThrow().confirmed()).isFalse();

    // ...e é o POST que confirma.
    Map<String, String> confirmForm = new LinkedHashMap<>();
    confirmForm.put("_csrf", csrfIn(confirmPage.body()));
    confirmForm.put("token", token);
    HttpResponse<String> confirmed = post("/cadastro/confirmar", confirmForm);
    assertThat(confirmed.statusCode()).isEqualTo(200);
    assertThat(confirmed.body()).contains("Conta ativada").contains(slugOf(suffix));
    assertThat(identityService.findForLogin(email).orElseThrow().confirmed()).isTrue();

    // Segunda tentativa com o mesmo link: recusada.
    HttpResponse<String> again = post("/cadastro/confirmar", confirmForm);
    assertThat(again.statusCode()).isEqualTo(400);
    assertThat(again.body()).contains("Link inválido ou expirado");
  }

  @Test
  @DisplayName("erros de validação voltam para o formulário, em português, sem criar nada")
  void validationErrorsAreShown() throws Exception {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String email = "web-" + suffix + "@empresa.com.br";
    String csrf = csrfIn(get("/cadastro").body());

    Map<String, String> form = validForm(csrf, suffix, email);
    form.put("password", "curta");
    form.put("passwordConfirm", "curta");
    HttpResponse<String> weak = post("/cadastro", form);
    assertThat(weak.statusCode()).isEqualTo(200);
    assertThat(weak.body()).contains("pelo menos 10 caracteres");

    form = validForm(csrf, suffix, email);
    form.put("passwordConfirm", "outra-senha-qualquer");
    assertThat(post("/cadastro", form).body()).contains("As senhas não são iguais");

    form = validForm(csrf, suffix, email);
    form.remove("acceptTerms");
    assertThat(post("/cadastro", form).body()).contains("Aceite os Termos de Serviço");

    assertThat(emails.sentTo(email)).isEmpty();
    assertThat(identityService.findForLogin(email)).isEmpty();
  }

  @Test
  @DisplayName("POST sem token CSRF é recusado")
  void postWithoutCsrfIsRejected() throws Exception {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    Map<String, String> form = validForm("", suffix, "web-" + suffix + "@empresa.com.br");
    form.remove("_csrf");

    assertThat(post("/cadastro", form).statusCode()).isEqualTo(403);
  }

  @Test
  @DisplayName("as telas saem com os cabeçalhos de segurança e sem script ou estilo inline")
  void securityHeadersAndNoInlineCode() throws Exception {
    HttpResponse<String> page = get("/cadastro");

    assertThat(page.headers().firstValue("Content-Security-Policy").orElseThrow())
        .contains("default-src 'self'")
        .contains("frame-ancestors 'none'")
        .doesNotContain("unsafe-inline");
    assertThat(page.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
    assertThat(page.headers().firstValue("Referrer-Policy")).hasValue("no-referrer");
    // A CSP bloquearia código inline: garantimos que as telas não dependem dele.
    assertThat(page.body()).doesNotContain("<script").doesNotContain(" style=");
  }

  @Test
  @DisplayName("rotas não liberadas continuam negadas, e só o health do actuator é público")
  void everythingElseIsDenied() throws Exception {
    // Sem login, rota não liberada leva ao /login (302). O importante: o conteúdo nunca é servido.
    for (String path : new String[] {"/admin", "/actuator/env"}) {
      HttpResponse<String> denied = get(path);
      assertThat(denied.statusCode()).as(path).isIn(302, 403);
      if (denied.statusCode() == 302) {
        assertThat(denied.headers().firstValue("Location").orElse("")).as(path).endsWith("/login");
      }
    }
    HttpResponse<String> health = get("/actuator/health");
    assertThat(health.statusCode()).isEqualTo(200);
    assertThat(health.body()).contains("UP");
  }

  @Test
  @DisplayName("termos e privacidade são públicos")
  void legalPagesArePublic() throws Exception {
    assertThat(get("/termos").body()).contains("Termos de Serviço");
    assertThat(get("/privacidade").body()).contains("Política de Privacidade");
  }
}
