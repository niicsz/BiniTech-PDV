package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.ApprovalsApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.ApprovalActionDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ApprovalDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ApprovalManagerDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ApprovalSettingsDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.OfflineRemovalDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.RequestApprovalDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SaveManagerPinDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.UpdateApprovalSettingsDTO;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.Actor;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.ApprovalRequest;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.OfflineRemoval;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.SettingsUpdate;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.SettingsView;
import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.utils.enums.ApprovalAction;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ApprovalController implements ApprovalsApi {

  private final ApprovalUseCasePort approvals;
  private final AuthenticatedUserProvider userProvider;

  public ApprovalController(ApprovalUseCasePort approvals, AuthenticatedUserProvider userProvider) {
    this.approvals = approvals;
    this.userProvider = userProvider;
  }

  @Override
  public ResponseEntity<ApprovalSettingsDTO> getApprovalSettings() {
    return ResponseEntity.ok(toDto(approvals.settings(actor())));
  }

  @Override
  public ResponseEntity<ApprovalSettingsDTO> updateApprovalSettings(UpdateApprovalSettingsDTO dto) {
    SettingsUpdate changes =
        new SettingsUpdate(
            dto.getEnabled(),
            dto.getDiscountLimitPercent(),
            dto.getGuardRemoval(),
            dto.getReviewOffline(),
            dto.getGuardCredit());
    return ResponseEntity.ok(toDto(approvals.updateSettings(actor(), changes)));
  }

  @Override
  public ResponseEntity<Void> saveManagerPin(SaveManagerPinDTO dto) {
    approvals.savePin(actor(), dto.getPin());
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<ApprovalDTO> requestApproval(RequestApprovalDTO dto) {
    Approval approval =
        approvals.approve(
            actor(),
            new ApprovalRequest(
                ApprovalAction.valueOf(dto.getAction().getValue()),
                dto.getManagerId(),
                dto.getPin(),
                dto.getTotal() == null ? 0 : dto.getTotal(),
                dto.getDiscount() == null ? 0 : dto.getDiscount(),
                dto.getDescription(),
                dto.getCustomerName(),
                dto.getSaleId()));
    return ResponseEntity.status(HttpStatus.CREATED).body(toDto(approval));
  }

  @Override
  public ResponseEntity<Void> registerOfflineRemovals(List<OfflineRemovalDTO> removals) {
    approvals.registerOfflineRemovals(
        actor(),
        removals.stream()
            .map(
                dto ->
                    new OfflineRemoval(
                        dto.getId(),
                        ApprovalAction.valueOf(dto.getAction().getValue()),
                        dto.getDescription(),
                        dto.getAt() == null ? null : dto.getAt().toInstant()))
            .toList());
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<List<ApprovalDTO>> listApprovals(LocalDate startDate, LocalDate endDate) {
    return ResponseEntity.ok(
        approvals.list(actor(), startDate, endDate).stream()
            .map(ApprovalController::toDto)
            .toList());
  }

  private Actor actor() {
    return new Actor(
        userProvider.getUserId(),
        userProvider.getDisplayName(),
        userProvider.getTenantId(),
        userProvider.getUserRole());
  }

  private static ApprovalSettingsDTO toDto(SettingsView view) {
    return new ApprovalSettingsDTO()
        .enabled(view.settings().enabled())
        .discountLimitPercent(view.settings().discountLimitPercent())
        .guardRemoval(view.settings().guardRemoval())
        .reviewOffline(view.settings().reviewOffline())
        .guardCredit(view.settings().guardCredit())
        .ownPin(view.ownPin())
        .managers(
            view.managers().stream()
                .map(manager -> new ApprovalManagerDTO().id(manager.id()).name(manager.name()))
                .toList());
  }

  private static ApprovalDTO toDto(Approval approval) {
    return new ApprovalDTO()
        .id(approval.id())
        .action(ApprovalActionDTO.fromValue(approval.action().name()))
        .operatorName(approval.operatorName())
        .managerName(approval.managerName())
        .total(approval.total())
        .discount(approval.discount())
        .description(approval.description())
        .createdAt(time(approval.createdAt()))
        .expiresAt(time(approval.expiresAt()))
        .usedAt(time(approval.usedAt()))
        .saleId(approval.saleId())
        .customerName(approval.customerName());
  }

  private static OffsetDateTime time(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
