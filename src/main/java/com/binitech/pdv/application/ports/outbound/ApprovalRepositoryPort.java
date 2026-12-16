package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.ApprovalSettings;
import com.binitech.pdv.domain.ManagerPin;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

public interface ApprovalRepositoryPort {

  ApprovalSettings findSettings(String tenantId);

  ApprovalSettings saveSettings(ApprovalSettings settings);

  Set<String> findUserIdsWithPin(String tenantId);

  Optional<ManagerPin> findPin(String userId, String tenantId);

  void savePin(ManagerPin pin);

  OptionalInt registerAttempt(String userId, String tenantId, Instant now);

  void clearAttempts(String userId, String tenantId);

  boolean insert(Approval approval);

  Optional<Approval> find(String id, String tenantId);

  boolean markUsed(String id, String tenantId, Instant now, boolean acceptExpired);

  void release(String id, String tenantId);

  void attachSale(String id, String tenantId, String saleId);

  List<Approval> findByPeriod(String tenantId, Instant startInclusive, Instant endExclusive);
}
