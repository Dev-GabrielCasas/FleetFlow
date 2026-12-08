package com.fleetflow.accounts;

import com.fleetflow.accounts.internal.Account;
import com.fleetflow.accounts.internal.AccountRepository;
import com.fleetflow.accounts.internal.Unit;
import com.fleetflow.accounts.internal.UnitRepository;
import com.fleetflow.shared.db.AccountScope;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Porta pública do módulo "accounts".
 *
 * <p>Os métodos recebem o accountId explicitamente. Quando houver usuário autenticado, esse id virá
 * dele, junto com userId e role (Fase 3: contexto {accountId, userId, role} + requirePermission).
 */
@Service
public class AccountService {

  /** Mesmo formato do CHECK da migration V1. Validar aqui dá uma mensagem melhor que a do banco. */
  private static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$");

  /** Nome da constraint única do slug (criada pelo Postgres em V1: tabela_coluna_key). */
  private static final String SLUG_CONSTRAINT = "account_slug_key";

  private static final int DEFAULT_MAX_EQUIPMENT = 30; // RF-08
  private static final String FIRST_UNIT_NAME = "Matriz"; // RF-09: toda conta nasce com 1 unidade

  private final AccountScope scope;
  private final AccountRepository accounts;
  private final UnitRepository units;

  public AccountService(AccountScope scope, AccountRepository accounts, UnitRepository units) {
    this.scope = scope;
    this.accounts = accounts;
    this.units = units;
  }

  /** Cria a conta e a primeira unidade, na mesma transação. */
  public AccountSummary register(String companyName, String slug) {
    return register(companyName, slug, Function.identity());
  }

  /**
   * Cria a conta e a primeira unidade e, NA MESMA TRANSAÇÃO, executa {@code inSameTransaction}
   * (por exemplo, criar o primeiro administrador). Se qualquer passo falhar, nada é gravado: não
   * existe conta "órfã" sem administrador.
   *
   * <p>Como o RLS permite cadastrar sem "bypass"? Geramos o UUID antes e abrimos o contexto JÁ com
   * ele. Assim a política (id = contexto) aceita o insert da própria conta, e nada além dela.
   *
   * <p>O trecho recebido roda dentro do contexto desta conta: deve usar repositórios diretamente e
   * NÃO pode abrir outro AccountScope (a trava de aninhamento o impediria).
   */
  public <T> T register(
      String companyName, String slug, Function<AccountSummary, T> inSameTransaction) {
    if (companyName == null || companyName.isBlank()) {
      throw new IllegalArgumentException("O nome da empresa é obrigatório");
    }
    if (slug == null || !SLUG.matcher(slug).matches()) {
      throw new IllegalArgumentException(
          "Slug inválido: use 3 a 40 caracteres entre letras minúsculas, números e hífen");
    }

    UUID accountId = UUID.randomUUID();
    try {
      return scope.call(
          accountId,
          () -> {
            // saveAndFlush: força o INSERT agora, para uma violação de unicidade estourar aqui
            // dentro, onde sabemos tratar. (Com id atribuído por nós, o Spring Data faz um SELECT
            // antes do INSERT; é inofensivo.)
            Account account =
                accounts.saveAndFlush(
                    new Account(accountId, slug, companyName.trim(), DEFAULT_MAX_EQUIPMENT));
            units.saveAndFlush(new Unit(UUID.randomUUID(), accountId, FIRST_UNIT_NAME, null));
            return inSameTransaction.apply(toSummary(account));
          });
    } catch (DataIntegrityViolationException e) {
      // O índice único do slug vale mesmo para linhas que o RLS esconde de nós.
      // Outras violações (ex.: e-mail do administrador) seguem para quem chamou.
      String detail = e.getMostSpecificCause().getMessage();
      if (detail != null && detail.contains(SLUG_CONSTRAINT)) {
        throw new SlugAlreadyTakenException(slug);
      }
      throw e;
    }
  }

  /** Busca uma conta por id, sob o contexto de {@code callerAccountId}. */
  public Optional<AccountSummary> findById(UUID callerAccountId, UUID requestedId) {
    // Se requestedId for de OUTRA conta, o RLS esconde a linha e o resultado é vazio.
    return scope.call(
        callerAccountId, () -> accounts.findById(requestedId).map(AccountService::toSummary));
  }

  /** Lista as unidades da conta do chamador. */
  public List<UnitSummary> listUnits(UUID callerAccountId) {
    return scope.call(
        callerAccountId,
        () ->
            units.findAllByOrderByNameAsc().stream().map(AccountService::toSummary).toList());
  }

  /**
   * Cria uma empresa (unidade/CNPJ) do grupo. Quem chama já checou a permissão: este módulo não
   * conhece usuários, só recebe o accountId (veja CompanyService, no módulo fleet).
   *
   * @param cnpj opcional; se informado, precisa ser válido (aceita pontos, barra e hífen)
   */
  public UnitSummary createUnit(UUID accountId, String name, String cnpj) {
    String cleanName = cleanUnitName(name);
    String digits = Cnpj.normalizeOrNull(cnpj);
    try {
      return scope.call(
          accountId,
          () ->
              toSummary(
                  units.saveAndFlush(new Unit(UUID.randomUUID(), accountId, cleanName, digits))));
    } catch (DataIntegrityViolationException e) {
      throw new UnitException(UnitException.DUPLICATE);
    }
  }

  public UnitSummary updateUnit(UUID accountId, UUID unitId, String name, String cnpj) {
    String cleanName = cleanUnitName(name);
    String digits = Cnpj.normalizeOrNull(cnpj);
    try {
      return scope.call(
          accountId,
          () -> {
            Unit unit =
                units
                    .findById(unitId)
                    .orElseThrow(() -> new UnitException(UnitException.NOT_FOUND));
            unit.update(cleanName, digits);
            return toSummary(units.saveAndFlush(unit));
          });
    } catch (DataIntegrityViolationException e) {
      throw new UnitException(UnitException.DUPLICATE);
    }
  }

  /** Vazio se a unidade não existir ou for de outra conta (o RLS a esconde). */
  public Optional<UnitSummary> findUnit(UUID callerAccountId, UUID unitId) {
    return scope.call(callerAccountId, () -> units.findById(unitId).map(AccountService::toSummary));
  }

  private static String cleanUnitName(String name) {
    String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");
    if (clean.isEmpty() || clean.length() > 80) {
      throw new UnitException(UnitException.INVALID_NAME);
    }
    return clean;
  }

  private static UnitSummary toSummary(Unit u) {
    return new UnitSummary(u.getId(), u.getName(), u.getCnpj());
  }

  private static AccountSummary toSummary(Account a) {
    return new AccountSummary(a.getId(), a.getSlug(), a.getName(), a.getMaxEquipment());
  }
}
