package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.ApprovalSettings;
import com.binitech.pdv.utils.enums.ApprovalAction;
import com.binitech.pdv.utils.enums.Role;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface ApprovalUseCasePort {

  record Actor(String userId, String username, String tenantId, Role role) {}

  record Manager(String id, String name) {}

  record SettingsView(ApprovalSettings settings, List<Manager> managers, boolean ownPin) {}

  record SettingsUpdate(
      boolean enabled,
      int discountLimitPercent,
      boolean guardRemoval,
      boolean reviewOffline,
      Boolean guardCredit) {}

  record ApprovalRequest(
      ApprovalAction action,
      String managerId,
      String pin,
      double total,
      double discount,
      String description,
      String customerName,
      String saleId) {}

  record OfflineRemoval(String id, ApprovalAction action, String description, Instant at) {}

  SettingsView settings(Actor actor);

  SettingsView updateSettings(Actor actor, SettingsUpdate changes);

  void savePin(Actor actor, String pin);

  Approval approve(Actor actor, ApprovalRequest request);

  void registerOfflineRemovals(Actor actor, List<OfflineRemoval> removals);

  List<Approval> list(Actor actor, LocalDate startDate, LocalDate endDate);
}
