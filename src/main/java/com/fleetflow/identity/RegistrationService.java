package com.fleetflow.identity;

import com.fleetflow.accounts.AccountService;
import com.fleetflow.accounts.AccountSummary;
import com.fleetflow.accounts.SlugAlreadyTakenException;
import com.fleetflow.accounts.Slugs;
import com.fleetflow.identity.RegistrationValidationException.FieldProblem;
import com.fleetflow.identity.internal.AppUser;
import com.fleetflow.identity.internal.AppUserRepository;
import com.fleetflow.identity.internal.EmailAddresses;
import com.fleetflow.identity.internal.LegalDocuments;
import com.fleetflow.identity.internal.LoginLookup;
import com.fleetflow.identity.internal.PasswordHasher;
import com.fleetflow.identity.internal.PasswordPolicy;
import com.fleetflow.shared.email.EmailMessage;
import com.fleetflow.shared.email.EmailSender;
import com.fleetflow.shared.ratelimit.RateLimiter;
import com.fleetflow.shared.security.Sha256;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Cadastro de empresa + primeiro administrador (RF-01, US-01).
 *
 * <p>Decisões que valem lembrar:
 *
 * <ul>
 *   <li><b>Atômico:</b> conta, unidade e administrador são criados na mesma transação. Não existe
 *       conta sem administrador.
 *   <li><b>Resposta uniforme:</b> o usuário vê o mesmo resultado quer o e-mail seja novo ou já
 *       exista. Quem descobre é o dono do e-mail, que recebe uma mensagem. Assim o formulário não
 *       serve para descobrir quem é cliente. O hash da senha é calculado nos dois casos, para o
 *       tempo de resposta não entregar a diferença.
 *   <li><b>Reenvio natural:</b> se o e-mail já existe mas ainda não foi confirmado, quem tenta de
 *       novo recebe um link novo (o anterior deixa de valer).
 *   <li><b>Limites:</b> por IP e por e-mail, para impedir automação em massa e evitar que alguém
 *       use o formulário para encher a caixa de entrada de terceiros.
 *   <li>O e-mail só é enviado DEPOIS do commit: nunca seguramos transação do banco esperando SMTP.
 * </ul>
 */
@Service
public class RegistrationService {

  private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);

  private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
  private static final Duration CONFIRMATION_VALIDITY = Duration.ofHours(24);
  private static final Duration SIGNUP_WINDOW = Duration.ofHours(1);
  private static final int MAX_SLUG_ATTEMPTS = 5;
  private static final String EMAIL_UNIQUE_CONSTRAINT = "app_user_email_key";

  /** SUBMITTED é a única resposta que o usuário vê, exista o e-mail ou não. */
  public enum Outcome {
    SUBMITTED,
    RATE_LIMITED
  }

  public record Command(
      String companyName,
      String adminName,
      String email,
      String password,
      boolean acceptedTerms,
      String clientIp) {

    /** Sem senha nem e-mail: um log descuidado não pode vazar credenciais ou dados pessoais. */
    @Override
    public String toString() {
      return "Command[companyName=" + companyName + "]";
    }
  }

  public record ConfirmedAccount(String companyName, String slug) {}

  private record ValidInput(String companyName, String adminName, String email) {}

  private final AccountService accountService;
  private final IdentityService identityService;
  private final AppUserRepository users;
  private final PasswordHasher hasher;
  private final LoginLookup loginLookup;
  private final AuthTokenService tokens;
  private final RateLimiter rateLimiter;
  private final EmailSender emailSender;
  private final MessageSource messages;
  private final String baseUrl;
  private final int maxPerIp;
  private final int maxPerEmail;

  public RegistrationService(
      AccountService accountService,
      IdentityService identityService,
      AppUserRepository users,
      PasswordHasher hasher,
      LoginLookup loginLookup,
      AuthTokenService tokens,
      RateLimiter rateLimiter,
      EmailSender emailSender,
      MessageSource messages,
      @Value("${fleetflow.public-base-url}") String baseUrl,
      @Value("${fleetflow.signup.max-per-ip}") int maxPerIp,
      @Value("${fleetflow.signup.max-per-email}") int maxPerEmail) {
    this.accountService = accountService;
    this.identityService = identityService;
    this.users = users;
    this.hasher = hasher;
    this.loginLookup = loginLookup;
    this.tokens = tokens;
    this.rateLimiter = rateLimiter;
    this.emailSender = emailSender;
    this.messages = messages;
    this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    this.maxPerIp = maxPerIp;
    this.maxPerEmail = maxPerEmail;
  }

  /**
   * @throws RegistrationValidationException se algum campo for inválido (nada é gravado nem
   *     contado no limite de tentativas)
   */
  public Outcome register(Command command) {
    ValidInput input = validate(command);

    if (!withinLimits(command.clientIp(), input.email())) {
      return Outcome.RATE_LIMITED;
    }

    // Sempre calculado, mesmo se o e-mail já existir: iguala o tempo de resposta.
    String passwordHash = hasher.hash(command.password());

    Optional<LoginCandidate> existing = loginLookup.byEmail(input.email());
    if (existing.isPresent()) {
      handleExistingEmail(existing.get(), input.email());
    } else {
      createAccountAndAdmin(input, passwordHash);
    }
    return Outcome.SUBMITTED;
  }

  /**
   * Ativa a conta a partir do token do e-mail. Devolve vazio se o token for inválido, expirado ou
   * já usado. O token é consumido ANTES de marcar o e-mail: se algo quebrar no meio, o usuário
   * refaz o cadastro e recebe um link novo (reenvio natural), em vez de um link que vale duas vezes.
   */
  public Optional<ConfirmedAccount> confirmEmail(String token) {
    Optional<TokenOwner> owner = tokens.consume(token, TokenPurpose.EMAIL_CONFIRMATION);
    if (owner.isEmpty()) {
      return Optional.empty();
    }
    identityService.markEmailVerified(owner.get().accountId(), owner.get().userId());
    return accountService
        .findById(owner.get().accountId(), owner.get().accountId())
        .map(account -> new ConfirmedAccount(account.name(), account.slug()));
  }

  // ---------------------------------------------------------------------------------------------

  private ValidInput validate(Command command) {
    List<FieldProblem> problems = new ArrayList<>();

    String company = clean(command.companyName());
    if (company.length() < 2 || company.length() > 120) {
      problems.add(
          new FieldProblem(
              "companyName",
              "registration.company.invalid",
              "Informe o nome da empresa (2 a 120 caracteres)."));
    }
    String name = clean(command.adminName());
    if (name.length() < 2 || name.length() > 120) {
      problems.add(
          new FieldProblem(
              "adminName", "registration.name.invalid", "Informe o seu nome (2 a 120 caracteres)."));
    }
    String email = EmailAddresses.normalizeOrNull(command.email());
    if (email == null) {
      problems.add(
          new FieldProblem(
              "email", "registration.email.invalid", "Informe um e-mail válido."));
    }
    try {
      PasswordPolicy.validate(
          command.password(), email == null ? new String[0] : new String[] {email});
    } catch (WeakPasswordException e) {
      // Sem chave no catálogo de propósito: a mensagem específica da política é a exibida.
      problems.add(new FieldProblem("password", "registration.password.weak", e.getMessage()));
    }
    if (!command.acceptedTerms()) {
      problems.add(
          new FieldProblem(
              "acceptTerms",
              "registration.terms.required",
              "Aceite os Termos de Serviço e a Política de Privacidade para continuar."));
    }

    if (!problems.isEmpty()) {
      throw new RegistrationValidationException(problems);
    }
    return new ValidInput(company, name, email);
  }

  private boolean withinLimits(String clientIp, String email) {
    String ip = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp;
    // O e-mail entra no limite como hash: a tabela de limites não guarda dado pessoal.
    return rateLimiter.tryAcquire("signup:ip:" + ip, maxPerIp, SIGNUP_WINDOW)
        && rateLimiter.tryAcquire("signup:email:" + Sha256.hex(email), maxPerEmail, SIGNUP_WINDOW);
  }

  private void createAccountAndAdmin(ValidInput input, String passwordHash) {
    String baseSlug = Slugs.fromCompanyName(input.companyName());
    for (int attempt = 0; attempt < MAX_SLUG_ATTEMPTS; attempt++) {
      String slug = attempt == 0 ? baseSlug : Slugs.withRandomSuffix(baseSlug);
      try {
        UserSummary admin =
            accountService.register(
                input.companyName(), slug, account -> saveAdmin(account, input, passwordHash));
        sendConfirmation(admin.accountId(), admin.id(), input.email());
        return;
      } catch (SlugAlreadyTakenException e) {
        log.debug("Slug já em uso, tentando outro (tentativa {})", attempt + 1);
      } catch (DataIntegrityViolationException e) {
        String detail = e.getMostSpecificCause().getMessage();
        if (detail != null && detail.contains(EMAIL_UNIQUE_CONSTRAINT)) {
          // Corrida rara: outra requisição cadastrou o mesmo e-mail entre a checagem e o insert.
          loginLookup.byEmail(input.email()).ifPresent(c -> handleExistingEmail(c, input.email()));
          return;
        }
        throw e;
      }
    }
    throw new IllegalStateException("Não foi possível gerar um código de empresa único");
  }

  /** Roda DENTRO da transação da conta (ver AccountService.register). */
  private UserSummary saveAdmin(AccountSummary account, ValidInput input, String passwordHash) {
    AppUser admin =
        AppUser.registeredAdmin(
            account.id(),
            input.adminName(),
            input.email(),
            passwordHash,
            LegalDocuments.CURRENT_VERSION,
            Instant.now());
    return IdentityService.toSummary(users.saveAndFlush(admin));
  }

  private void handleExistingEmail(LoginCandidate existing, String email) {
    if (!existing.confirmed()) {
      // Ainda não confirmou: manda um link novo (o anterior deixa de valer).
      sendConfirmation(existing.accountId(), existing.userId(), email);
    } else {
      // Já é cliente: avisa o dono do e-mail, sem criar nada.
      emailSender.send(
          new EmailMessage(
              email,
              messages.getMessage("email.duplicate.subject", null, PT_BR),
              messages.getMessage("email.duplicate.body", new Object[] {baseUrl}, PT_BR)));
    }
  }

  private void sendConfirmation(java.util.UUID accountId, java.util.UUID userId, String email) {
    String token =
        tokens.issue(accountId, userId, TokenPurpose.EMAIL_CONFIRMATION, CONFIRMATION_VALIDITY);
    String link =
        baseUrl + "/cadastro/confirmar?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    emailSender.send(
        new EmailMessage(
            email,
            messages.getMessage("email.confirmation.subject", null, PT_BR),
            messages.getMessage("email.confirmation.body", new Object[] {link}, PT_BR)));
  }

  private static String clean(String value) {
    return value == null ? "" : value.strip();
  }
}
