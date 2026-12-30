package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.ApprovalAction;
import java.time.Duration;
import java.time.Instant;

public record Approval(
    String id,
    String tenantId,
    ApprovalAction action,
    String operatorId,
    String operatorName,
    String managerId,
    String managerName,
    double total,
    double discount,
    String description,
    Instant createdAt,
    Instant expiresAt,
    Instant usedAt,
    String saleId,
    String customerName,
    String targetSaleId) {

  public static final Duration VALIDITY = Duration.ofMinutes(15);
  public static final int MAX_DESCRIPTION_LENGTH = 300;

  public boolean covers(String userId, double saleTotal, double saleDiscount) {
    return action == ApprovalAction.DISCOUNT
        && operatorId.equals(userId)
        && Money.compare(total, saleTotal) == 0
        && Money.compare(saleDiscount, discount) <= 0;
  }

  public boolean coversCredit(String userId, double credit, String saleCustomerName) {
    return action == ApprovalAction.CREDIT
        && operatorId.equals(userId)
        && Money.compare(credit, total) <= 0
        && CustomerName.same(customerName, saleCustomerName);
  }

  public boolean coversCancellation(String userId, String cancelledSaleId, double saleTotal) {
    return action == ApprovalAction.CANCEL_SALE
        && operatorId.equals(userId)
        && cancelledSaleId.equals(targetSaleId)
        && Money.compare(total, saleTotal) == 0;
  }
}
