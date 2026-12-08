package com.fleetflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.identity.CreatedOperator;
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

/** Telas de equipamentos e obras ponta a ponta (MFA obrigatório desligado: foco é o cadastro). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "fleetflow.login.max-failures-per-ip=10000",
      "fleetflow.mfa.enforce-for-managers=false"
    })
class WebFleetTest extends IdentityTestSupport {

  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"");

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

  private HttpResponse<String> submit(HttpClient c, String formPage, String action, Map<String, String> fields)
      throws IOException, InterruptedException {
    Matcher m = CSRF.matcher(get(c, formPage).body());
    assertThat(m.find()).as("formulário sem token CSRF").isTrue();
    Map<String, String> form = new LinkedHashMap<>();
    form.put("_csrf", m.group(1));
    form.putAll(fields);
    return post(c, action, form);
  }

  private void login(HttpClient c, String login, String password) throws Exception {
    submit(c, "/login", "/login", Map.of("login", login, "password", password));
  }

  private static String idOf(String listHtml, String code) {
    // O primeiro formulário de ação da linha carrega o id do ativo: /app/equipamentos/{id}/leitura
    Matcher m = Pattern.compile("/app/equipamentos/([0-9a-f-]{36})/editar").matcher(listHtml);
    assertThat(m.find()).as("ativo %s na lista", code).isTrue();
    return m.group(1);
  }

  @Test
  @DisplayName("admin cadastra equipamento e obra pelas telas; operador recebe 403")
  void adminRegistersOperatorIsDenied() throws Exception {
    AccountSummary account = newAccount("frota");
    String email = "darlan-" + suffix() + "@frota.com.br";
    UserSummary admin = identityService.createWithEmail(account.id(), Role.ADMIN, email, STRONG_PASSWORD);
    identityService.markEmailVerified(account.id(), admin.id());

    HttpClient c = browser();
    login(c, email, STRONG_PASSWORD);

    // Equipamento: cria, aparece na lista; repetir mostra o erro no formulário.
    Map<String, String> form =
        Map.of(
            "code", "D4 01", "type", "TRATOR_ESTEIRA", "brand", "Caterpillar", "model", "D4",
            "plate", "", "serialNumber", "SER-D4-01", "meterUnit", "HOURS", "meterReading", "1234,5");
    HttpResponse<String> created = submit(c, "/app/equipamentos/novo", "/app/equipamentos", form);
    assertThat(created.statusCode()).isEqualTo(302);
    String list = get(c, "/app/equipamentos").body();
    assertThat(list).contains("D4 01").contains("Trator de esteira").contains("1.234,5 h").contains("SER-D4-01");

    HttpResponse<String> repeated = submit(c, "/app/equipamentos/novo", "/app/equipamentos", form);
    assertThat(repeated.statusCode()).isEqualTo(200);
    assertThat(repeated.body()).contains("Já existe um cadastro com essa identificação");

    HttpResponse<String> badMeter =
        submit(
            c,
            "/app/equipamentos/novo",
            "/app/equipamentos",
            Map.of("code", "D6 02", "type", "OUTRO", "meterUnit", "HOURS", "meterReading", "abc"));
    assertThat(badMeter.body()).contains("Leitura inválida");

    // Atualizar a leitura: sobe pode; diminuir não.
    String id = idOf(list, "D4 01");
    assertThat(submit(c, "/app/equipamentos", "/app/equipamentos/" + id + "/leitura", Map.of("meterReading", "1300")).statusCode()).isEqualTo(302);
    assertThat(get(c, "/app/equipamentos").body()).contains("1.300,0 h");
    submit(c, "/app/equipamentos", "/app/equipamentos/" + id + "/leitura", Map.of("meterReading", "10"));
    HttpResponse<String> afterDecrease = get(c, "/app/equipamentos");
    assertThat(afterDecrease.body()).contains("1.300,0 h").doesNotContain("10,0 h");

    // Busca por texto.
    assertThat(get(c, "/app/equipamentos?q=caterpillar").body()).contains("D4 01");
    assertThat(get(c, "/app/equipamentos?q=naoexiste").body()).doesNotContain("D4 01");

    // Empresas do grupo: o administrador cria uma; ela aparece na lista e no formulário do ativo.
    HttpResponse<String> company =
        submit(c, "/app/empresas/nova", "/app/empresas", Map.of("name", "GF Terraplanagem", "cnpj", "11.222.333/0001-81"));
    assertThat(company.statusCode()).isEqualTo(302);
    assertThat(get(c, "/app/empresas").body()).contains("GF Terraplanagem").contains("11.222.333/0001-81");
    HttpResponse<String> badCnpj =
        submit(c, "/app/empresas/nova", "/app/empresas", Map.of("name", "Outra", "cnpj", "11.222.333/0001-82"));
    assertThat(badCnpj.body()).contains("CNPJ inválido");
    assertThat(get(c, "/app/equipamentos/novo").body()).contains("GF Terraplanagem");

    // Obra.
    HttpResponse<String> site =
        submit(c, "/app/obras/nova", "/app/obras", Map.of("name", "Loteamento Dubai", "client", "Dubai SPE", "address", "Rua A"));
    assertThat(site.statusCode()).isEqualTo(302);
    assertThat(get(c, "/app/obras").body()).contains("Loteamento Dubai").contains("Dubai SPE");

    // O operador entra (já com a senha trocada) e não acessa o cadastro.
    CreatedOperator op = identityService.createOperator(account.id(), "zeca", "Zeca");
    String newPassword = "Escavadeira-Nova-" + suffix();
    identityService.changePassword(account.id(), op.user().id(), op.temporaryPassword(), newPassword);
    HttpClient operator = browser();
    login(operator, "zeca@" + account.slug(), newPassword);
    assertThat(get(operator, "/app").statusCode()).isEqualTo(200);
    assertThat(get(operator, "/app/equipamentos").statusCode()).isEqualTo(403);
    assertThat(get(operator, "/app/equipamentos/novo").statusCode()).isEqualTo(403);
    assertThat(get(operator, "/app/obras").statusCode()).isEqualTo(403);
    assertThat(get(operator, "/app/empresas").statusCode()).isEqualTo(403);
    assertThat(get(operator, "/app/empresas/nova").statusCode()).isEqualTo(403);
  }
}
