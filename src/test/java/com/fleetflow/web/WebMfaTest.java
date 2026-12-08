package com.fleetflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.MfaService;
import com.fleetflow.identity.Role;
import com.fleetflow.identity.UserSummary;
import com.fleetflow.identity.internal.Base32;
import com.fleetflow.identity.internal.Totp;
import com.fleetflow.support.IdentityTestSupport;
import com.fleetflow.support.RecordingEmailSender;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Verificação em duas etapas e recuperação de senha, ponta a ponta pela rede. Aqui o MFA
 * obrigatório está LIGADO (padrão), ao contrário do WebLoginTest.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "fleetflow.login.max-failures-per-ip=10000",
      "fleetflow.reset.max-per-ip=10000",
      "fleetflow.mfa.enforce-for-managers=true"
    })
class WebMfaTest extends IdentityTestSupport {

  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"");
  private static final Pattern SECRET = Pattern.compile("id=\"mfa-secret\"[^>]*>([A-Z2-7 ]+)<");
  private static final Pattern RECOVERY = Pattern.compile("class=\"recovery-code\">([A-Z2-7 ]+)<");

  @Value("${local.server.port}")
  int port;

  @Autowired MfaService mfa;
  @Autowired RecordingEmailSender emails;

  // ---- helpers -------------------------------------------------------------------------------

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

  private static String location(HttpResponse<?> r) {
    return r.headers().firstValue("Location").orElse("");
  }

  /** Abre a página, pega o CSRF dela e envia o formulário. */
  private HttpResponse<String> submit(HttpClient c, String formPage, String action, Map<String, String> fields)
      throws IOException, InterruptedException {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("_csrf", csrfIn(get(c, formPage).body()));
    form.putAll(fields);
    return post(c, action, form);
  }

  private HttpResponse<String> login(HttpClient c, String login, String password)
      throws IOException, InterruptedException {
    return submit(c, "/login", "/login", Map.of("login", login, "password", password));
  }

  private void logout(HttpClient c) throws IOException, InterruptedException {
    // /login/mfa e /conta/mfa/configurar têm o botão "Cancelar e sair"; /app também sai.
    String csrf = csrfIn(get(c, "/conta/senha").body());
    post(c, "/logout", Map.of("_csrf", csrf));
  }

  private UserSummary confirmedAdmin(AccountSummary account, String email) {
    UserSummary admin = identityService.createWithEmail(account.id(), Role.ADMIN, email, STRONG_PASSWORD);
    identityService.markEmailVerified(account.id(), admin.id());
    return admin;
  }

  private static String codeAt(String secret, long stepOffset) {
    return Totp.code(Base32.decode(secret), Totp.stepAt(System.currentTimeMillis()) + stepOffset);
  }

  private static String wrongCode(String secret) {
    return Totp.code(Base32.decode(secret), 1L);
  }

  // ---- MFA -----------------------------------------------------------------------------------

  @Test
  @DisplayName("admin é obrigado a configurar o MFA, e depois precisa do código para entrar")
  void adminMustEnrollThenNeedsCode() throws Exception {
    HttpClient c = browser();
    AccountSummary account = newAccount("mfaweb");
    String email = "dono-" + suffix() + "@mfaweb.com.br";
    confirmedAdmin(account, email);

    assertThat(location(login(c, email, STRONG_PASSWORD))).contains("/app");
    HttpResponse<String> gated = get(c, "/app");
    assertThat(gated.statusCode()).isEqualTo(302);
    assertThat(location(gated)).endsWith("/conta/mfa/configurar");

    HttpResponse<String> setup = get(c, "/conta/mfa/configurar");
    assertThat(setup.statusCode()).isEqualTo(200);
    assertThat(setup.body()).contains("data:image/png;base64,");
    Matcher secretMatcher = SECRET.matcher(setup.body());
    assertThat(secretMatcher.find()).isTrue();
    String secret = secretMatcher.group(1).replace(" ", "");

    HttpResponse<String> wrong =
        submit(c, "/conta/mfa/configurar", "/conta/mfa/configurar", Map.of("code", wrongCode(secret)));
    assertThat(wrong.statusCode()).isEqualTo(200);
    assertThat(wrong.body()).contains("Código inválido");

    HttpResponse<String> done =
        submit(c, "/conta/mfa/configurar", "/conta/mfa/configurar", Map.of("code", codeAt(secret, 0)));
    assertThat(done.statusCode()).isEqualTo(200);
    List<String> recoveryCodes = new ArrayList<>();
    Matcher codes = RECOVERY.matcher(done.body());
    while (codes.find()) {
      recoveryCodes.add(codes.group(1).replace(" ", ""));
    }
    assertThat(recoveryCodes).hasSize(10);
    assertThat(get(c, "/app").statusCode()).as("depois de configurar, entra").isEqualTo(200);

    // Novo login: senha certa NÃO basta, falta o código.
    logout(c);
    HttpClient second = browser();
    assertThat(location(login(second, email, STRONG_PASSWORD))).contains("/app");
    HttpResponse<String> pending = get(second, "/app");
    assertThat(pending.statusCode()).isEqualTo(302);
    assertThat(location(pending)).endsWith("/login/mfa");
    assertThat(get(second, "/login/mfa").statusCode()).isEqualTo(200);

    HttpResponse<String> badCode =
        submit(second, "/login/mfa", "/login/mfa", Map.of("code", wrongCode(secret)));
    assertThat(badCode.body()).contains("Código inválido");
    assertThat(get(second, "/app").statusCode()).as("ainda pendente").isEqualTo(302);

    // O intervalo seguinte (+1) vale e é posterior ao usado na configuração.
    HttpResponse<String> ok = submit(second, "/login/mfa", "/login/mfa", Map.of("code", codeAt(secret, 1)));
    assertThat(ok.statusCode()).isEqualTo(302);
    assertThat(get(second, "/app").statusCode()).isEqualTo(200);
  }

  @Test
  @DisplayName("código de recuperação entra uma vez; na segunda é recusado")
  void recoveryCodeLogsInOnce() throws Exception {
    AccountSummary account = newAccount("rec");
    String email = "rec-" + suffix() + "@mfaweb.com.br";
    UserSummary admin = confirmedAdmin(account, email);
    String secret = mfa.beginEnrollment(account.id(), admin.id(), email).secret();
    String recovery = mfa.confirmEnrollment(account.id(), admin.id(), codeAt(secret, 0)).get(0);

    HttpClient c = browser();
    login(c, email, STRONG_PASSWORD);
    HttpResponse<String> ok = submit(c, "/login/mfa", "/login/mfa", Map.of("code", recovery.toLowerCase()));
    assertThat(ok.statusCode()).isEqualTo(302);
    assertThat(get(c, "/app").statusCode()).isEqualTo(200);

    HttpClient again = browser();
    login(again, email, STRONG_PASSWORD);
    HttpResponse<String> reused = submit(again, "/login/mfa", "/login/mfa", Map.of("code", recovery));
    assertThat(reused.body()).contains("Código inválido");
    assertThat(get(again, "/app").statusCode()).isEqualTo(302);
  }

  @Test
  @DisplayName("5 códigos errados bloqueiam a verificação por 15 minutos, até para o certo")
  void wrongCodesLockTheVerification() throws Exception {
    AccountSummary account = newAccount("lock");
    String email = "lock-" + suffix() + "@mfaweb.com.br";
    UserSummary admin = confirmedAdmin(account, email);
    String secret = mfa.beginEnrollment(account.id(), admin.id(), email).secret();
    mfa.confirmEnrollment(account.id(), admin.id(), codeAt(secret, 0));

    HttpClient c = browser();
    login(c, email, STRONG_PASSWORD);
    for (int i = 0; i < 5; i++) {
      assertThat(submit(c, "/login/mfa", "/login/mfa", Map.of("code", wrongCode(secret))).body())
          .contains("Código inválido");
    }

    HttpResponse<String> locked = submit(c, "/login/mfa", "/login/mfa", Map.of("code", codeAt(secret, 1)));
    assertThat(locked.statusCode()).isEqualTo(200);
    assertThat(locked.body()).contains("Muitas tentativas");
    assertThat(get(c, "/app").statusCode()).isEqualTo(302);
  }

  @Test
  @DisplayName("sem login, as telas de MFA não abrem")
  void mfaScreensRequireLogin() throws Exception {
    HttpClient c = browser();
    assertThat(location(get(c, "/login/mfa"))).endsWith("/login");
    assertThat(location(get(c, "/conta/mfa/configurar"))).endsWith("/login");
  }

  // ---- recuperação de senha ------------------------------------------------------------------

  @Test
  @DisplayName("recuperação de senha: link de uso único, resposta uniforme e sessões encerradas")
  void passwordResetFlow() throws Exception {
    AccountSummary account = newAccount("reset");
    String email = "reset-" + suffix() + "@mfaweb.com.br";
    confirmedAdmin(account, email);
    String newPassword = "Escavadeira-Nova-" + suffix();

    // Uma sessão já aberta, que deve cair quando a senha for trocada.
    HttpClient victim = browser();
    login(victim, email, STRONG_PASSWORD);
    assertThat(get(victim, "/app").statusCode()).isIn(200, 302);

    HttpClient c = browser();
    HttpResponse<String> known = submit(c, "/senha/esqueci", "/senha/esqueci", Map.of("email", email));
    HttpResponse<String> unknown =
        submit(c, "/senha/esqueci", "/senha/esqueci", Map.of("email", "ninguem-" + suffix() + "@mfaweb.com.br"));
    assertThat(location(known)).endsWith("/senha/esqueci/enviado");
    assertThat(location(unknown)).as("mesma resposta para e-mail inexistente").isEqualTo(location(known));
    assertThat(emails.sentTo(email)).hasSize(1);

    String token = RecordingEmailSender.tokenIn(emails.sentTo(email).get(0));
    assertThat(get(c, "/senha/redefinir?token=invalido").statusCode()).isEqualTo(400);
    assertThat(get(c, "/senha/redefinir?token=" + token).statusCode()).isEqualTo(200);

    // Senha fraca não queima o link.
    Map<String, String> weak = Map.of("token", token, "newPassword", "curta", "newPasswordConfirm", "curta");
    HttpResponse<String> weakResponse = submit(c, "/senha/redefinir?token=" + token, "/senha/redefinir", weak);
    assertThat(weakResponse.statusCode()).isEqualTo(200);
    assertThat(weakResponse.body()).contains("pelo menos 10 caracteres");
    assertThat(get(c, "/senha/redefinir?token=" + token).statusCode()).as("link continua válido").isEqualTo(200);

    Map<String, String> good =
        Map.of("token", token, "newPassword", newPassword, "newPasswordConfirm", newPassword);
    HttpResponse<String> done = submit(c, "/senha/redefinir?token=" + token, "/senha/redefinir", good);
    assertThat(location(done)).endsWith("/login?changed");
    assertThat(emails.sentTo(email)).as("aviso de senha alterada").hasSize(2);

    // Uso único.
    HttpResponse<String> reuse = submit(c, "/senha/esqueci", "/senha/redefinir", good);
    assertThat(reuse.statusCode()).isEqualTo(400);

    // Senha antiga morreu, a nova vale e a sessão aberta caiu.
    assertThat(location(login(browser(), email, STRONG_PASSWORD))).endsWith("/login?error=invalid");
    assertThat(location(login(browser(), email, newPassword))).contains("/app");
    HttpResponse<String> victimAfter = get(victim, "/app");
    assertThat(victimAfter.statusCode()).isEqualTo(302);
    assertThat(location(victimAfter)).endsWith("/login");
  }
}
