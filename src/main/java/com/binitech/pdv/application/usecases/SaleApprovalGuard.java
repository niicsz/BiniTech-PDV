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
import java.util.Optional;
import java.util.function.DoubleSupplier;

public class SaleApprovalGuard {

  static final String OFFLINE_REASON = "Venda feita sem internet, sem NFC-e.";

  private final ApprovalRepositoryPort approvals;
  private final Clock clock;

  public SaleApprovalGuard(ApprovalRepositoryPort approvals, Clock clock) {
    this.approvals = approvals;
    this.clock = clock;
  }

  public void authorizeDiscount(Sale sale, String userId, String tenantId, Role role) {
    sale.setApprovedBy(null);
    double total = sale.productsAfterPromotions();
    ApprovalSettings settings = settingsFor(tenantId, role);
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
    ApprovalSettings settings = settingsFor(tenantId, role);
    if (settings == null) {
      sale.setApprovalId(null);
      return;
    }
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
    if (settings.exceedsLimit(expectedTotal, given.doubleValue())) {
      sale.setReviewReason(
          String.format(
              Locale.forLanguageTag("pt-BR"),
              "Venda sem internet com desconto de R$ %.2f, acima do limite de %d%% e sem liberação do gerente.",
              given,
              settings.discountLimitPercent()));
    } else if (settings.reviewOffline()) {
      sale.setReviewReason(OFFLINE_REASON);
    }
  }

  public void release(Sale sale, String tenantId) {
    if (sale.getApprovalId() != null) {
      approvals.release(sale.getApprovalId(), tenantId);
    }
  }

  public void attach(Sale saved, String tenantId) {
    if (saved.getApprovalId() != null) {
      approvals.attachSale(saved.getApprovalId(), tenantId, saved.getId());
    }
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
    if (sale.getApprovalId() == null || sale.getApprovalId().isBlank()) {
      return Optional.empty();
    }
    return approvals
        .find(sale.getApprovalId(), tenantId)
        .filter(a -> a.covers(userId, sale.productsAfterPromotions(), sale.getDiscount()))
        .filter(a -> approvals.markUsed(a.id(), tenantId, clock.instant(), acceptExpired));
  }
}
