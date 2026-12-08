package com.fleetflow.fleet;

import com.fleetflow.accounts.AccountService;
import com.fleetflow.accounts.UnitSummary;
import com.fleetflow.fleet.internal.Equipment;
import com.fleetflow.fleet.internal.EquipmentRepository;
import com.fleetflow.fleet.internal.Site;
import com.fleetflow.fleet.internal.SiteRepository;
import com.fleetflow.identity.AccessControl;
import com.fleetflow.identity.CurrentUser;
import com.fleetflow.identity.Permission;
import com.fleetflow.shared.db.AccountScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/**
 * Inventário de ativos (RF-10) e obras (RF-11), com busca, filtro e paginação (RF-12).
 *
 * <ul>
 *   <li>Cadastrar, editar e desativar exige FLEET_MANAGE (administrador e gestor). A checagem é a
 *       primeira linha de cada método; o accountId vem da sessão, nunca de parâmetro.
 *   <li>As listas de itens ATIVOS ({@link #listActiveEquipment}, {@link #listActiveSites}) também
 *       servem ao operador, que escolhe a máquina e a obra ao lançar a produção.
 *   <li>Limite de equipamentos ativos por conta (RF-08): vale ao criar e ao reativar.
 *   <li>A leitura (horas ou km) nunca diminui (RF-16): o serviço confere e o banco tem um gatilho
 *       como rede de segurança.
 * </ul>
 */
@Service
public class FleetService {

  public static final int PAGE_SIZE = 20;

  private static final Pattern CODE = Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{N} ._/-]{0,29}$");
  private static final Pattern PLATE = Pattern.compile("^[A-Z0-9]{7}$");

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

  /**
   * Lista para a tela de gestão: ativos primeiro, por identificação.
   *
   * @param query texto procurado em identificação, marca, modelo, placa e série (pode ser vazio)
   * @param status filtra pela situação (null = todas)
   * @param page página, começando em 0
   */
  public PageResult<EquipmentSummary> listEquipment(String query, EquipmentStatus status, int page) {
    return listEquipment(query, status, null, page);
  }

  /**
   * Igual ao anterior, podendo filtrar pela empresa dona.
   *
   * @param unitId empresa (null = todas)
   */
  public PageResult<EquipmentSummary> listEquipment(
      String query, EquipmentStatus status, UUID unitId, int page) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    String pattern = likePattern(query);
    List<EquipmentStatus> statuses =
        status == null ? List.of(EquipmentStatus.values()) : List.of(status);
    // Estas consultas abrem a própria transação: ficam ANTES do scope.call (não aninha).
    Map<UUID, String> companies = companyNames(caller.accountId());
    List<UUID> unitIds = unitId == null ? List.copyOf(companies.keySet()) : List.of(unitId);
    PageRequest request =
        PageRequest.of(
            Math.max(page, 0),
            PAGE_SIZE,
            Sort.by(Sort.Order.desc("active"), Sort.Order.asc("code").ignoreCase()));
    return scope.call(
        caller.accountId(),
        () -> {
          Page<Equipment> result = equipment.search(pattern, statuses, unitIds, request);
          return new PageResult<>(
              result.getContent().stream().map(e -> toSummary(e, companies)).toList(),
              result.getNumber(),
              result.getTotalPages(),
              result.getTotalElements());
        });
  }

  /** Só os ativos, para escolher ao lançar produção ou abrir manutenção. */
  public List<EquipmentSummary> listActiveEquipment() {
    CurrentUser caller =
        access.requireAnyPermission(Permission.FLEET_MANAGE, Permission.PRODUCTION_LOG_CREATE);
    Map<UUID, String> companies = companyNames(caller.accountId());
    return scope.call(
        caller.accountId(),
        () ->
            equipment.findAllByActiveTrueOrderByCodeAsc().stream()
                .map(e -> toSummary(e, companies))
                .toList());
  }

  public EquipmentSummary getEquipment(UUID id) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    Map<UUID, String> companies = companyNames(caller.accountId());
    return scope.call(caller.accountId(), () -> toSummary(loadEquipment(id), companies));
  }

  public EquipmentSummary createEquipment(EquipmentData input) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    EquipmentData data = cleanEquipment(input);

    // Estas consultas abrem a própria transação: ficam ANTES do scope.call (não aninha).
    int max = accounts.findById(caller.accountId(), caller.accountId()).orElseThrow().maxEquipment();
    Map<UUID, String> companies = companyNames(caller.accountId());
    UUID unitId = resolveCompany(data.unitId(), companies);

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
                          Equipment.create(
                              caller.accountId(),
                              unitId,
                              new EquipmentData(
                                  data.code(), data.type(), data.brand(), data.model(),
                                  data.modelYear(), data.plate(), data.serialNumber(),
                                  data.meterUnit(), data.meterReading(), unitId))),
                      companies);
                }));
  }

  public EquipmentSummary updateEquipment(UUID id, EquipmentData input) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    EquipmentData data = cleanEquipment(input);
    Map<UUID, String> companies = companyNames(caller.accountId());
    if (data.unitId() != null) {
      resolveCompany(data.unitId(), companies); // empresa precisa ser desta conta
    }
    return saving(
        () ->
            scope.call(
                caller.accountId(),
                () -> {
                  Equipment e = loadEquipment(id);
                  requireNotLower(data.meterReading(), e.getMeterReading());
                  e.apply(data);
                  return toSummary(equipment.saveAndFlush(e), companies);
                }));
  }

  /** Atualiza só a leitura (horas ou km). Nunca pode ser menor que a atual (RF-16). */
  public EquipmentSummary updateMeterReading(UUID id, BigDecimal reading) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    BigDecimal clean = cleanMeter(reading);
    Map<UUID, String> companies = companyNames(caller.accountId());
    return scope.call(
        caller.accountId(),
        () -> {
          Equipment e = loadEquipment(id);
          requireNotLower(clean, e.getMeterReading());
          e.setMeterReading(clean);
          return toSummary(equipment.saveAndFlush(e), companies);
        });
  }

  /** Desativar não apaga: o histórico continua apontando para o ativo. */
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

  /** Obras para a tela de gestão: ativas primeiro (concluídas depois), por nome. */
  public PageResult<SiteSummary> listSites(String query, int page) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    String pattern = likePattern(query);
    PageRequest request =
        PageRequest.of(
            Math.max(page, 0),
            PAGE_SIZE,
            Sort.by(Sort.Order.desc("active"), Sort.Order.asc("name").ignoreCase()));
    return scope.call(
        caller.accountId(),
        () -> {
          Page<Site> result = sites.search(pattern, request);
          return new PageResult<>(
              result.getContent().stream().map(FleetService::toSummary).toList(),
              result.getNumber(),
              result.getTotalPages(),
              result.getTotalElements());
        });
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

  public SiteSummary createSite(SiteData input) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    SiteData data = cleanSite(input);
    return saving(
        () ->
            scope.call(
                caller.accountId(),
                () -> toSummary(sites.saveAndFlush(Site.create(caller.accountId(), data)))));
  }

  public SiteSummary updateSite(UUID id, SiteData input) {
    CurrentUser caller = access.requirePermission(Permission.FLEET_MANAGE);
    SiteData data = cleanSite(input);
    return saving(
        () ->
            scope.call(
                caller.accountId(),
                () -> {
                  Site s = loadSite(id);
                  s.apply(data);
                  return toSummary(sites.saveAndFlush(s));
                }));
  }

  /** active = false conclui a obra; true a reabre. */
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

  private static void requireNotLower(BigDecimal newReading, BigDecimal current) {
    if (newReading.compareTo(current) < 0) {
      throw new FleetException(FleetException.METER_DECREASE);
    }
  }

  /** Os índices únicos do banco são a palavra final sobre duplicidade (valem sob concorrência). */
  private static <T> T saving(Supplier<T> work) {
    try {
      return work.get();
    } catch (DataIntegrityViolationException e) {
      throw new FleetException(FleetException.DUPLICATE);
    }
  }

  /** Texto livre de busca -> padrão LIKE em minúsculas; % e _ digitados são ignorados. */
  private static String likePattern(String query) {
    String clean =
        query == null ? "" : query.trim().toLowerCase(Locale.ROOT).replaceAll("[%_\\\\]", "");
    return "%" + clean + "%";
  }

  private static EquipmentData cleanEquipment(EquipmentData in) {
    if (in == null) {
      throw new FleetException(FleetException.INVALID_CODE);
    }
    String code = squash(in.code());
    if (!CODE.matcher(code).matches()) {
      throw new FleetException(FleetException.INVALID_CODE);
    }
    if (in.type() == null) {
      throw new FleetException(FleetException.INVALID_TYPE);
    }
    if (in.meterUnit() == null) {
      throw new FleetException(FleetException.INVALID_UNIT);
    }
    Integer year = in.modelYear();
    if (year != null && (year < 1950 || year > 2100)) {
      throw new FleetException(FleetException.INVALID_YEAR);
    }
    String plate = optional(in.plate(), 0, null);
    if (plate != null) {
      plate = plate.toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "");
      if (!PLATE.matcher(plate).matches()) {
        throw new FleetException(FleetException.INVALID_PLATE);
      }
    }
    return new EquipmentData(
        code,
        in.type(),
        optional(in.brand(), 40, FleetException.INVALID_BRAND),
        optional(in.model(), 60, FleetException.INVALID_MODEL),
        year,
        plate,
        optional(in.serialNumber(), 40, FleetException.INVALID_SERIAL),
            in.meterUnit(),
            cleanMeter(in.meterReading()),
            in.unitId());


  }

  private static SiteData cleanSite(SiteData in) {
    if (in == null) {
      throw new FleetException(FleetException.INVALID_NAME);
    }
    String name = squash(in.name());
    if (name.isEmpty() || name.length() > 80) {
      throw new FleetException(FleetException.INVALID_NAME);
    }
    return new SiteData(
        name,
        optional(in.client(), 80, FleetException.INVALID_CLIENT),
        optional(in.address(), 160, FleetException.INVALID_ADDRESS));
  }

  private static BigDecimal cleanMeter(BigDecimal meter) {
    if (meter == null || meter.signum() < 0) {
      throw new FleetException(FleetException.INVALID_METER);
    }
    return meter.setScale(1, RoundingMode.HALF_UP);
  }

  /** Aparar e colapsar espaços; vazio vira null; maior que o limite dá o erro indicado. */
  private static String optional(String text, int max, String errorCode) {
    String clean = squash(text);
    if (clean.isEmpty()) {
      return null;
    }
    if (max > 0 && clean.length() > max) {
      throw new FleetException(errorCode);
    }
    return clean;
  }

  private static String squash(String text) {
    return text == null ? "" : text.trim().replaceAll("\\s+", " ");
  }

  /** id -> nome das empresas da conta. Abre a própria transação: chamar fora de um AccountScope. */
  private Map<UUID, String> companyNames(UUID accountId) {
    return accounts.listUnits(accountId).stream()
        .collect(Collectors.toMap(UnitSummary::id, UnitSummary::name));
  }

  /** Empresa pedida (ou a primeira da conta, se não pediu). Empresa de outra conta = inválida. */
  private static UUID resolveCompany(UUID requested, Map<UUID, String> companies) {
    if (requested == null) {
      // MVP/compatibilidade: sem empresa informada, usa a primeira por nome (a "Matriz").
      return companies.entrySet().stream()
          .min(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
          .orElseThrow(() -> new FleetException(FleetException.INVALID_COMPANY))
          .getKey();
    }
    if (!companies.containsKey(requested)) {
      throw new FleetException(FleetException.INVALID_COMPANY);
    }
    return requested;
  }

  private static EquipmentSummary toSummary(Equipment e, Map<UUID, String> companies) {
    return new EquipmentSummary(
        e.getId(),
        e.getCode(),
        e.getType(),
        e.getBrand(),
        e.getModel(),
        e.getModelYear(),
        e.getPlate(),
        e.getSerialNumber(),
        e.getMeterUnit(),
        e.getMeterReading(),
        e.getStatus(),
        e.isActive(),
        e.getUnitId(),
        companies.get(e.getUnitId()));
  }

  private static SiteSummary toSummary(Site s) {
    return new SiteSummary(s.getId(), s.getName(), s.getClient(), s.getAddress(), s.isActive());
  }
}
