package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.ApprovalRepositoryPort;
import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.ApprovalSettings;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.Role;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class SaleApprovalGuard {

  static final String OFFLINE_REASON = "Venda feita sem internet, sem NFC-e.";
  static final String CREDIT_REASON = "Venda sem internet no fiado, sem liberação do gerente.";

  private final ApprovalRepositoryPort approvals;
  private final Clock clock;

  public SaleApprovalGuard(ApprovalRepositoryPort approvals, Clock clock) {
    this.approvals = approvals;
    this.clock = clock;
  }

  public void authorize(Sale sale, String userId, String tenantId, Role role) {
    ApprovalSettings settings = settingsFor(tenantId, role);
    authorizeDiscount(sale, settings, userId, tenantId);
    try {
      authorizeCredit(sale, settings, userId, tenantId);
    } catch (BusinessException e) {
      sale.setCreditApprovalId(null);
      release(sale, tenantId);
      throw e;
    }
  }

  private void authorizeCredit(
      Sale sale, ApprovalSettings settings, String userId, String tenantId) {
    sale.setCreditApprovedBy(null);
    if (settings == null || !settings.guardCredit() || sale.creditAmount() <= 0) {
      sale.setCreditApprovalId(null);
      return;
    }
    Approval approval =
        usableCredit(sale, userId, tenantId, false)
            .orElseThrow(
                () -> new BusinessException("Venda no fiado precisa da liberação do gerente."));
    sale.setCreditApprovedBy(approval.managerName());
  }

  private void authorizeDiscount(
      Sale sale, ApprovalSettings settings, String userId, String tenantId) {
    sale.setApprovedBy(null);
    double total = sale.productsAfterPromotions();
    if (settings == null || !settings.exceedsLimit(total, sale.getDiscount())) {
      sale.setApprovalId(null);
      return;
    }
    Approval approval =
        usable(sale, userId, tenantId, false)
            .orElseThrow(
                () ->
                    new BusinessException(
                        "Este desconto passa do limite de "
                            + settings.discountLimitPercent()
                            + "% e precisa da liberação do gerente."));
    sale.setApprovedBy(approval.managerName());
  }

  public void reviewOffline(
      Sale sale, DoubleSupplier expected, String userId, String tenantId, Role role) {
    sale.setApprovedBy(null);
    sale.setCreditApprovedBy(null);
    ApprovalSettings settings = settingsFor(tenantId, role);
    if (settings == null) {
      sale.setApprovalId(null);
      sale.setCreditApprovalId(null);
      return;
    }
    boolean unapprovedCredit = !reviewCredit(sale, settings, userId, tenantId);
    double expectedTotal = expected.getAsDouble();
    BigDecimal given =
        Money.of(expectedTotal)
            .subtract(Money.of(sale.productsAfterPromotions()))
            .add(Money.of(sale.getDiscount()));
    Optional<Approval> approval = Optional.empty();
    if (settings.exceedsLimit(expectedTotal, given.doubleValue())) {
      approval = usable(sale, userId, tenantId, true);
    }
    if (approval.isPresent()) {
      sale.setApprovedBy(approval.get().managerName());
      given = given.subtract(Money.of(sale.getDiscount()));
    } else {
      sale.setApprovalId(null);
    }
    String discountReason = null;
    if (settings.exceedsLimit(expectedTotal, given.doubleValue())) {
      discountReason =
          String.format(
              Locale.forLanguageTag("pt-BR"),
              "Venda sem internet com desconto de R$ %.2f, acima do limite de %d%% e sem liberação do gerente.",
              given,
              settings.discountLimitPercent());
    }
    String reasons =
        Stream.of(discountReason, unapprovedCredit ? CREDIT_REASON : null)
            .filter(Objects::nonNull)
            .collect(Collectors.joining(" "));
    if (!reasons.isEmpty()) {
      sale.setReviewReason(reasons);
    } else if (settings.reviewOffline()) {
      sale.setReviewReason(OFFLINE_REASON);
    }
  }

  private boolean reviewCredit(
      Sale sale, ApprovalSettings settings, String userId, String tenantId) {
    if (!settings.guardCredit() || sale.creditAmount() <= 0) {
      sale.setCreditApprovalId(null);
      return true;
    }
    Optional<Approval> approval = usableCredit(sale, userId, tenantId, true);
    if (approval.isEmpty()) {
      sale.setCreditApprovalId(null);
      return false;
    }
    sale.setCreditApprovedBy(approval.get().managerName());
    return true;
  }

  public void release(Sale sale, String tenantId) {
    if (sale.getApprovalId() != null) {
      approvals.release(sale.getApprovalId(), tenantId);
    }
    if (sale.getCreditApprovalId() != null) {
      approvals.release(sale.getCreditApprovalId(), tenantId);
    }
  }

  public void attach(Sale saved, String tenantId) {
    if (saved.getApprovalId() != null) {
      approvals.attachSale(saved.getApprovalId(), tenantId, saved.getId());
    }
    if (saved.getCreditApprovalId() != null) {
      approvals.attachSale(saved.getCreditApprovalId(), tenantId, saved.getId());
    }
  }

  public void authorizeCancellation(Sale sale, String approvalId, String userId, String tenantId) {
    use(
            approvalId,
            tenantId,
            false,
            a -> a.coversCancellation(userId, sale.getId(), sale.getTotalAmount()))
        .orElseThrow(
            () -> new BusinessException("Cancelar a venda precisa da liberação do gerente."));
  }

  public void releaseCancellation(String approvalId, String tenantId) {
    approvals.release(approvalId, tenantId);
  }

  public void attachCancellation(String approvalId, String tenantId, String saleId) {
    approvals.attachSale(approvalId, tenantId, saleId);
  }

  private ApprovalSettings settingsFor(String tenantId, Role role) {
    if (ApprovalUseCaseImpl.isManager(role)) {
      return null;
    }
    ApprovalSettings settings = approvals.findSettings(tenantId);
    return settings.enabled() ? settings : null;
  }

  private Optional<Approval> usable(
      Sale sale, String userId, String tenantId, boolean acceptExpired) {
    return use(
        sale.getApprovalId(),
        tenantId,
        acceptExpired,
        a -> a.covers(userId, sale.productsAfterPromotions(), sale.getDiscount()));
  }

  private Optional<Approval> usableCredit(
      Sale sale, String userId, String tenantId, boolean acceptExpired) {
    return use(
        sale.getCreditApprovalId(),
        tenantId,
        acceptExpired,
        a -> a.coversCredit(userId, sale.creditAmount(), sale.getCustomerName()));
  }

  private Optional<Approval> use(
      String id, String tenantId, boolean acceptExpired, Predicate<Approval> covers) {
    if (id == null || id.isBlank()) {
      return Optional.empty();
    }
    return approvals
        .find(id, tenantId)
        .filter(covers)
        .filter(a -> approvals.markUsed(a.id(), tenantId, clock.instant(), acceptExpired));
  }
}
