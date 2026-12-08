package com.fleetflow.fleet;

import com.fleetflow.accounts.AccountService;
import com.fleetflow.fleet.internal.Equipment;
import com.fleetflow.fleet.internal.EquipmentRepository;
import com.fleetflow.fleet.internal.Site;
import com.fleetflow.fleet.internal.SiteRepository;
import com.fleetflow.identity.AccessControl;
import com.fleetflow.identity.CurrentUser;
import com.fleetflow.identity.Permission;
import com.fleetflow.shared.db.AccountScope;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Cadastro de equipamentos (RF-10) e obras (RF-11).
 *
 * <ul>
 *   <li>Cadastrar, editar e desativar exige FLEET_MANAGE (administrador e gestor). A checagem é a
 *       primeira linha de cada método; o accountId vem da sessão, nunca de parâmetro.
 *   <li>As listas de itens ATIVOS ({@link #listActiveEquipment}, {@link #listActiveSites}) também
 *       servem ao operador, que escolhe a máquina e a obra ao lançar a produção.
 *   <li>Limite de equipamentos ativos por conta (RF-08): vale ao criar e ao reativar. Sob dois
 *       cadastros simultâneos a conta pode passar do limite por 1; é limite comercial, não de
 *       segurança, então não travamos a tabela por isso.
 *   <li>O horímetro informado aqui é a leitura ATUAL da máquina; os apontamentos vão atualizá-lo.
 * </ul>
 */
@Service
public class FleetService {

  private static final Pattern CODE =
      Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{N} ._/-]{0,29}$");

  private final AccessControl access;
  private final AccountScope scope;
  private final AccountService accounts;
  private final EquipmentRepository equipment;
  private final SiteRepository sites;

  public FleetService(
      AccessControl access,
      AccountScope scope,
      AccountService accounts,
      EquipmentRepository equipment,
      SiteRepository sites) {
    this.access = access;
    this.scope = scope;
    this.accounts = accounts;
    this.equipment = equipment;
    this.sites = sites;
  }

  // ---- equipamentos --------------------------------------------------------------------------

  /** Todos (ativos primeiro), para a tela de gestão. */
  public List<EquipmentSummary> listEquipment() {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    return scope.call(
        caller.accountId(),
        () ->
            equipment.findAll().stream()
                .map(FleetService::toSummary)
                .sorted(
                    Comparator.comparing((EquipmentSummary e) -> !e.active())
                        .thenComparing(EquipmentSummary::code, String.CASE_INSENSITIVE_ORDER))
                .toList());
  }

  /** Só os ativos, para escolher ao lançar produção. */
  public List<EquipmentSummary> listActiveEquipment() {
    CurrentUser caller =
        access.requireAnyPermission(Permission.FLEET_MANAGE, Permission.PRODUCTION_LOG_CREATE);
    return scope.call(
        caller.accountId(),
        () ->
            equipment.findAllByActiveTrueOrderByCodeAsc().stream()
                .map(FleetService::toSummary)
                .toList());
  }

  public EquipmentSummary getEquipment(UUID id) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    return scope.call(caller.accountId(), () -> toSummary(loadEquipment(id)));
  }

  public EquipmentSummary createEquipment(
      String code, EquipmentType type, String model, BigDecimal hourMeter) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    String cleanCode = cleanCode(code);
    String cleanModel = cleanModel(model);
    BigDecimal meter = checkMeter(hourMeter);
    EquipmentType cleanType = checkType(type);

    // Estas duas consultas abrem a própria transação: ficam ANTES do scope.call (não aninha).
    int max = accounts.findById(caller.accountId(), caller.accountId()).orElseThrow().maxEquipment();
    UUID unitId = accounts.listUnits(caller.accountId()).getFirst().id(); // MVP: uma unidade

    return saving(
        () ->
            scope.call(
                caller.accountId(),
                () -> {
                  if (equipment.countByActiveTrue() >= max) {
                    throw new FleetException(FleetException.LIMIT_REACHED);
                  }
                  return toSummary(
                      equipment.saveAndFlush(
                          new Equipment(
                              caller.accountId(), unitId, cleanCode, cleanType, cleanModel, meter)));
                }));
  }

  public EquipmentSummary updateEquipment(
      UUID id, String code, EquipmentType type, String model, BigDecimal hourMeter) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    String cleanCode = cleanCode(code);
    String cleanModel = cleanModel(model);
    BigDecimal meter = checkMeter(hourMeter);
    EquipmentType cleanType = checkType(type);
    return saving(
        () ->
            scope.call(
                caller.accountId(),
                () -> {
                  Equipment e = loadEquipment(id);
                  e.update(cleanCode, cleanType, cleanModel, meter);
                  return toSummary(equipment.saveAndFlush(e));
                }));
  }

  /** Desativar não apaga: o histórico continua apontando para a máquina. */
  public void setEquipmentActive(UUID id, boolean active) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    int max =
        active
            ? accounts.findById(caller.accountId(), caller.accountId()).orElseThrow().maxEquipment()
            : Integer.MAX_VALUE;
    scope.run(
        caller.accountId(),
        () -> {
          Equipment e = loadEquipment(id);
          if (active && !e.isActive() && equipment.countByActiveTrue() >= max) {
            throw new FleetException(FleetException.LIMIT_REACHED);
          }
          e.setActive(active);
        });
  }

  // ---- obras ---------------------------------------------------------------------------------

  public List<SiteSummary> listSites() {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    return scope.call(
        caller.accountId(),
        () ->
            sites.findAll().stream()
                .map(FleetService::toSummary)
                .sorted(
                    Comparator.comparing((SiteSummary s) -> !s.active())
                        .thenComparing(SiteSummary::name, String.CASE_INSENSITIVE_ORDER))
                .toList());
  }

  public List<SiteSummary> listActiveSites() {
    CurrentUser caller =
        access.requireAnyPermission(Permission.FLEET_MANAGE, Permission.PRODUCTION_LOG_CREATE);
    return scope.call(
        caller.accountId(),
        () -> sites.findAllByActiveTrueOrderByNameAsc().stream().map(FleetService::toSummary).toList());
  }

  public SiteSummary getSite(UUID id) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    return scope.call(caller.accountId(), () -> toSummary(loadSite(id)));
  }

  public SiteSummary createSite(String name) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    String clean = cleanSiteName(name);
    return saving(
        () ->
            scope.call(
                caller.accountId(),
                () -> toSummary(sites.saveAndFlush(new Site(caller.accountId(), clean)))));
  }

  public SiteSummary renameSite(UUID id, String name) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    String clean = cleanSiteName(name);
    return saving(
        () ->
            scope.call(
                caller.accountId(),
                () -> {
                  Site s = loadSite(id);
                  s.rename(clean);
                  return toSummary(sites.saveAndFlush(s));
                }));
  }

  public void setSiteActive(UUID id, boolean active) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    scope.run(caller.accountId(), () -> loadSite(id).setActive(active));
  }

  // ---------------------------------------------------------------------------------------------

  /** Só chamar dentro de um AccountScope: o RLS faz "de outra empresa" virar "não encontrado". */
  private Equipment loadEquipment(UUID id) {
    return equipment.findById(id).orElseThrow(() -> new FleetException(FleetException.NOT_FOUND));
  }

  private Site loadSite(UUID id) {
    return sites.findById(id).orElseThrow(() -> new FleetException(FleetException.NOT_FOUND));
  }

  /** O índice único do banco é a palavra final sobre duplicidade (vale mesmo sob concorrência). */
  private static <T> T saving(java.util.function.Supplier<T> work) {
    try {
      return work.get();
    } catch (DataIntegrityViolationException e) {
      throw new FleetException(FleetException.DUPLICATE);
    }
  }

  private static String cleanCode(String code) {
    String clean = code == null ? "" : code.trim().replaceAll("\\s+", " ");
    if (!CODE.matcher(clean).matches()) {
      throw new FleetException(FleetException.INVALID_CODE);
    }
    return clean;
  }

  private static String cleanModel(String model) {
    String clean = model == null ? "" : model.trim().replaceAll("\\s+", " ");
    if (clean.isEmpty()) {
      return null;
    }
    if (clean.length() > 60) {
      throw new FleetException(FleetException.INVALID_MODEL);
    }
    return clean;
  }

  private static String cleanSiteName(String name) {
    String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");
    if (clean.isEmpty() || clean.length() > 80) {
      throw new FleetException(FleetException.INVALID_NAME);
    }
    return clean;
  }

  private static BigDecimal checkMeter(BigDecimal meter) {
    if (meter == null || meter.signum() < 0) {
      throw new FleetException(FleetException.INVALID_HOUR_METER);
    }
    return meter;
  }

  private static EquipmentType checkType(EquipmentType type) {
    if (type == null) {
      throw new FleetException(FleetException.INVALID_TYPE);
    }
    return type;
  }

  private static EquipmentSummary toSummary(Equipment e) {
    return new EquipmentSummary(
        e.getId(), e.getCode(), e.getType(), e.getModel(), e.getHourMeter(), e.isActive());
  }

  private static SiteSummary toSummary(Site s) {
    return new SiteSummary(s.getId(), s.getName(), s.isActive());
  }
}
