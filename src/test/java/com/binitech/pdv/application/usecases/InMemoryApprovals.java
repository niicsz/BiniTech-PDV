package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.ApprovalRepositoryPort;
import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.ApprovalSettings;
import com.binitech.pdv.domain.ManagerPin;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;

class InMemoryApprovals implements ApprovalRepositoryPort {

  final Map<String, ApprovalSettings> settings = new HashMap<>();
  final Map<String, ManagerPin> pins = new HashMap<>();
  final Map<String, Integer> failures = new HashMap<>();
  final Map<String, Approval> approvals = new HashMap<>();

  @Override
  public ApprovalSettings findSettings(String tenantId) {
    return settings.getOrDefault(tenantId, ApprovalSettings.defaults(tenantId));
  }

  @Override
  public ApprovalSettings saveSettings(ApprovalSettings changed) {
    settings.put(changed.tenantId(), changed);
    return changed;
  }

  @Override
  public Set<String> findUserIdsWithPin(String tenantId) {
    return pins.values().stream()
        .filter(pin -> pin.tenantId().equals(tenantId))
        .map(ManagerPin::userId)
        .collect(Collectors.toSet());
  }

  @Override
  public Optional<ManagerPin> findPin(String userId, String tenantId) {
    return Optional.ofNullable(pins.get(userId)).filter(pin -> pin.tenantId().equals(tenantId));
  }

  @Override
  public void savePin(ManagerPin pin) {
    pins.put(pin.userId(), pin);
    failures.remove(pin.userId());
  }

  @Override
  public OptionalInt registerAttempt(String userId, String tenantId, Instant now) {
    if (failures.getOrDefault(userId, 0) >= ManagerPin.MAX_FAILURES) {
      return OptionalInt.empty();
    }
    return OptionalInt.of(failures.merge(userId, 1, Integer::sum));
  }

  @Override
  public void clearAttempts(String userId, String tenantId) {
    failures.remove(userId);
  }

  @Override
  public boolean insert(Approval approval) {
    return approvals.putIfAbsent(approval.id(), approval) == null;
  }

  @Override
  public Optional<Approval> find(String id, String tenantId) {
    return Optional.ofNullable(approvals.get(id)).filter(a -> a.tenantId().equals(tenantId));
  }

  @Override
  public boolean markUsed(String id, String tenantId, Instant now, boolean acceptExpired) {
    Approval approval = find(id, tenantId).orElse(null);
    if (approval == null
        || approval.usedAt() != null
        || (!acceptExpired && !approval.expiresAt().isAfter(now))) {
      return false;
    }
    approvals.put(id, with(approval, now, approval.saleId()));
    return true;
  }

  @Override
  public void release(String id, String tenantId) {
    find(id, tenantId)
        .filter(a -> a.saleId() == null)
        .ifPresent(a -> approvals.put(id, with(a, null, null)));
  }

  @Override
  public void attachSale(String id, String tenantId, String saleId) {
    find(id, tenantId).ifPresent(a -> approvals.put(id, with(a, a.usedAt(), saleId)));
  }

  @Override
  public List<Approval> findByPeriod(
      String tenantId, Instant startInclusive, Instant endExclusive) {
    return approvals.values().stream()
        .filter(a -> a.tenantId().equals(tenantId))
        .filter(
            a -> !a.createdAt().isBefore(startInclusive) && a.createdAt().isBefore(endExclusive))
        .toList();
  }

  private static Approval with(Approval a, Instant usedAt, String saleId) {
    return new Approval(
        a.id(),
        a.tenantId(),
        a.action(),
        a.operatorId(),
        a.operatorName(),
        a.managerId(),
        a.managerName(),
        a.total(),
        a.discount(),
        a.description(),
        a.createdAt(),
        a.expiresAt(),
        usedAt,
        saleId,
        a.customerName(),
        a.targetSaleId());
  }
}
