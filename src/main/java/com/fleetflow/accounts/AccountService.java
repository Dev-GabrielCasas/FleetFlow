package com.fleetflow.accounts;

import com.fleetflow.accounts.internal.Account;
import com.fleetflow.accounts.internal.AccountRepository;
import com.fleetflow.accounts.internal.Unit;
import com.fleetflow.accounts.internal.UnitRepository;
import com.fleetflow.shared.db.AccountScope;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Porta pública do módulo "accounts".
 *
 * <p>Nesta fase os métodos recebem o accountId explicitamente. Quando o login existir (módulo
 * identity), esse id virá do usuário autenticado, junto com userId e role (ver Fase 3: contexto
 * {accountId, userId, role} + requirePermission).
 */
@Service
public class AccountService {

  /** Mesmo formato do CHECK da migration V1. Validar aqui dá uma mensagem melhor que a do banco. */
  private static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$");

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

  /**
   * Cria a conta e a primeira unidade, na mesma transação.
   *
   * <p>Como o RLS permite cadastrar sem "bypass"? Geramos o UUID antes e abrimos o contexto JÁ com
   * ele. Assim a política (id = contexto) aceita o insert da própria conta, e nada além dela.
   */
  public AccountSummary register(String companyName, String slug) {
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
            // saveAndFlush: força o INSERT agora, para uma violação de unicidade estourar
            // aqui dentro (onde sabemos tratar) e não só no commit.
            // Obs.: como o id é atribuído por nós, o Spring Data faz um SELECT antes do INSERT
            // (merge). É inofensivo; podemos otimizar depois, se valer a pena.
            Account account =
                accounts.saveAndFlush(
                    new Account(accountId, slug, companyName.trim(), DEFAULT_MAX_EQUIPMENT));
            units.saveAndFlush(new Unit(UUID.randomUUID(), accountId, FIRST_UNIT_NAME, null));
            return toSummary(account);
          });
    } catch (DataIntegrityViolationException e) {
      // O índice único do slug vale mesmo para linhas que o RLS esconde de nós.
      // Ainda não distinguimos qual constraint foi violada: no MVP, o único caminho
      // realista aqui é o slug duplicado. Se surgirem outros, refinamos.
      throw new SlugAlreadyTakenException(slug);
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
            units.findAllByOrderByNameAsc().stream()
                .map(u -> new UnitSummary(u.getId(), u.getName(), u.getCnpj()))
                .toList());
  }

  private static AccountSummary toSummary(Account a) {
    return new AccountSummary(a.getId(), a.getSlug(), a.getName(), a.getMaxEquipment());
  }
}
