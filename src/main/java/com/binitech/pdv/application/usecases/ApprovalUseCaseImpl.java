package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort;
import com.binitech.pdv.application.ports.outbound.ApprovalRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PinHashPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.ApprovalSettings;
import com.binitech.pdv.domain.ManagerPin;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.TooManyRequestsException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.ApprovalAction;
import com.binitech.pdv.utils.enums.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ApprovalUseCaseImpl implements ApprovalUseCasePort {

  private static final Logger log = LoggerFactory.getLogger(ApprovalUseCaseImpl.class);
  static final Set<Role> MANAGERS = EnumSet.of(Role.SUPER_ADMIN, Role.ADMIN, Role.TENANT_ADMIN);
  static final int MAX_PERIOD_DAYS = 31;
  static final int OFFLINE_MAX_AGE_DAYS = 30;

  private final ApprovalRepositoryPort approvals;
  private final UserRepositoryPort users;
  private final PinHashPort hashes;
  private final ZoneId businessZone;
  private final Clock clock;

  public ApprovalUseCaseImpl(
      ApprovalRepositoryPort approvals,
      UserRepositoryPort users,
      PinHashPort hashes,
      ZoneId businessZone,
      Clock clock) {
    this.approvals = approvals;
    this.users = users;
    this.hashes = hashes;
    this.businessZone = businessZone;
    this.clock = clock;
  }

  static boolean isManager(Role role) {
    return role != null && MANAGERS.contains(role);
  }

  @Override
  public SettingsView settings(Actor actor) {
    Set<String> withPin = approvals.findUserIdsWithPin(actor.tenantId());
    List<Manager> managers =
        users.findAllByTenantId(actor.tenantId()).stream()
            .filter(user -> withPin.contains(user.getId()))
            .filter(ApprovalUseCaseImpl::canApprove)
            .map(user -> new Manager(user.getId(), displayName(user)))
            .sorted(Comparator.comparing(Manager::name, String.CASE_INSENSITIVE_ORDER))
            .toList();
    return new SettingsView(
        approvals.findSettings(actor.tenantId()), managers, withPin.contains(actor.userId()));
  }

  @Override
  public SettingsView updateSettings(Actor actor, SettingsUpdate changes) {
    requireManager(actor);
    ApprovalSettings settings =
        new ApprovalSettings(
                actor.tenantId(),
                changes.enabled(),
                changes.discountLimitPercent(),
                changes.guardRemoval(),
                changes.reviewOffline(),
                changes.guardCredit() == null
                    ? approvals.findSettings(actor.tenantId()).guardCredit()
                    : changes.guardCredit(),
                clock.instant())
            .validated();
    if (settings.enabled() && settings(actor).managers().isEmpty()) {
      throw new BusinessException("Cadastre o seu PIN antes de ligar a liberação do gerente.");
    }
    approvals.saveSettings(settings);
    if (log.isInfoEnabled()) {
      log.info(
          "Liberação do gerente atualizada: tenantId={} ligada={} limite={}%",
          LogSanitizer.maskId(actor.tenantId()),
          settings.enabled(),
          settings.discountLimitPercent());
    }
    return settings(actor);
  }

  @Override
  public void savePin(Actor actor, String pin) {
    requireManager(actor);
    ManagerPin.requireValid(pin);
    approvals.savePin(
        new ManagerPin(actor.userId(), actor.tenantId(), hashes.encode(pin), clock.instant()));
    if (log.isInfoEnabled()) {
      log.info("PIN do gerente salvo: userId={}", LogSanitizer.maskId(actor.userId()));
    }
  }

  @Override
  public Approval approve(Actor actor, ApprovalRequest request) {
    if (!approvals.findSettings(actor.tenantId()).enabled()) {
      throw new BusinessException("A liberação do gerente está desligada nesta loja.");
    }
    if (request.action() == null) {
      throw new BusinessException("Informe o que precisa ser liberado.");
    }
    boolean discount = request.action() == ApprovalAction.DISCOUNT;
    if (discount
        && (Money.compare(request.discount(), 0) <= 0
            || Money.compare(request.discount(), request.total()) >= 0)) {
      throw new BusinessException("Informe um desconto maior que zero e menor que o total.");
    }
    String customerName = creditCustomer(request);
    String targetSaleId = cancelledSale(request);
    User manager = verifyPin(actor, request.managerId(), request.pin());
    Instant now = clock.instant();
    Approval approval =
        new Approval(
            UUID.randomUUID().toString(),
            actor.tenantId(),
            request.action(),
            actor.userId(),
            actor.username(),
            manager.getId(),
            displayName(manager),
            Money.round(request.total()),
            discount ? Money.round(request.discount()) : 0,
            description(request.description()),
            now,
            request.action().belongsToSale() ? now.plus(Approval.VALIDITY) : null,
            request.action().belongsToSale() ? null : now,
            null,
            customerName,
            targetSaleId);
    approvals.insert(approval);
    if (log.isInfoEnabled()) {
      log.info(
          "Liberação registrada: tenantId={} acao={} gerente={}",
          LogSanitizer.maskId(actor.tenantId()),
          approval.action(),
          LogSanitizer.maskId(manager.getId()));
    }
    return approval;
  }

  private static String creditCustomer(ApprovalRequest request) {
    if (request.action() != ApprovalAction.CREDIT) {
      return null;
    }
    String customerName = CustomerDirectory.clean(request.customerName());
    if (customerName == null || Money.compare(request.total(), 0) <= 0) {
      throw new BusinessException("Informe o cliente e o valor do fiado.");
    }
    return customerName;
  }

  private static String cancelledSale(ApprovalRequest request) {
    if (request.action() != ApprovalAction.CANCEL_SALE) {
      return null;
    }
    if (request.saleId() == null || request.saleId().isBlank()) {
      throw new BusinessException("Informe a venda que será cancelada.");
    }
    return request.saleId();
  }

  private User verifyPin(Actor actor, String managerId, String pin) {
    Optional<User> manager =
        managerId == null
            ? Optional.empty()
            : users
                .findByIdAndTenantId(managerId, actor.tenantId())
                .filter(ApprovalUseCaseImpl::canApprove);
    Optional<ManagerPin> stored =
        manager.flatMap(user -> approvals.findPin(user.getId(), actor.tenantId()));
    if (stored.isEmpty()) {
      throw new BusinessException("PIN incorreto.");
    }
    OptionalInt failures = approvals.registerAttempt(managerId, actor.tenantId(), clock.instant());
    if (failures.isEmpty()) {
      throw new TooManyRequestsException(
          "PIN bloqueado por "
              + ManagerPin.LOCK.toMinutes()
              + " minutos por causa das tentativas erradas. O gerente pode salvar um PIN novo para desbloquear.");
    }
    if (pin == null || !hashes.matches(pin, stored.get().hash())) {
      if (log.isWarnEnabled()) {
        log.warn(
            "PIN do gerente incorreto: tenantId={} operador={} tentativa={}",
            LogSanitizer.maskId(actor.tenantId()),
            LogSanitizer.maskId(actor.userId()),
            failures.getAsInt());
      }
      int left = ManagerPin.MAX_FAILURES - failures.getAsInt();
      throw new BusinessException(
          left > 0
              ? "PIN incorreto. Tentativas restantes: " + left + "."
              : "PIN incorreto. O PIN foi bloqueado por "
                  + ManagerPin.LOCK.toMinutes()
                  + " minutos.");
    }
    approvals.clearAttempts(managerId, actor.tenantId());
    return manager.orElseThrow();
  }

  @Override
  public void registerOfflineRemovals(Actor actor, List<OfflineRemoval> removals) {
    if (removals == null || removals.isEmpty()) {
      return;
    }
    Instant now = clock.instant();
    Instant oldest = now.minus(OFFLINE_MAX_AGE_DAYS, ChronoUnit.DAYS);
    for (OfflineRemoval removal : removals) {
      if (removal.action() == null || removal.action().belongsToSale()) {
        throw new BusinessException("Só a retirada de item pode ser registrada sem internet.");
      }
      Instant at = removal.at() == null || removal.at().isAfter(now) ? now : removal.at();
      approvals.insert(
          new Approval(
              removal.id(),
              actor.tenantId(),
              removal.action(),
              actor.userId(),
              actor.username(),
              null,
              null,
              0,
              0,
              description(removal.description()),
              at.isBefore(oldest) ? oldest : at,
              null,
              now,
              null,
              null,
              null));
    }
  }

  @Override
  public List<Approval> list(Actor actor, LocalDate startDate, LocalDate endDate) {
    requireManager(actor);
    if (startDate == null || endDate == null || endDate.isBefore(startDate)) {
      throw new BusinessException("Informe um período válido.");
    }
    if (ChronoUnit.DAYS.between(startDate, endDate) >= MAX_PERIOD_DAYS) {
      throw new BusinessException("O período pode ter no máximo " + MAX_PERIOD_DAYS + " dias.");
    }
    return approvals.findByPeriod(
        actor.tenantId(),
        startDate.atStartOfDay(businessZone).toInstant(),
        endDate.plusDays(1).atStartOfDay(businessZone).toInstant());
  }

  private static boolean canApprove(User user) {
    return user.isActive() && isManager(user.getRole());
  }

  private static void requireManager(Actor actor) {
    if (!isManager(actor.role())) {
      throw new PermissionDeniedException(
          "Só o administrador da loja configura e consulta as liberações.");
    }
  }

  private static String displayName(User user) {
    return user.getName() == null || user.getName().isBlank() ? user.getUsername() : user.getName();
  }

  private static String description(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String text = value.trim();
    return text.length() <= Approval.MAX_DESCRIPTION_LENGTH
        ? text
        : text.substring(0, Approval.MAX_DESCRIPTION_LENGTH);
  }
}
