package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import java.math.BigDecimal;
import java.time.Instant;

public record ApprovalSettings(
    String tenantId,
    boolean enabled,
    int discountLimitPercent,
    boolean guardRemoval,
    boolean reviewOffline,
    boolean guardCredit,
    Instant updatedAt) {

  public static final int DEFAULT_LIMIT_PERCENT = 10;
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  public static ApprovalSettings defaults(String tenantId) {
    return new ApprovalSettings(tenantId, false, DEFAULT_LIMIT_PERCENT, true, true, true, null);
  }

  public ApprovalSettings validated() {
    if (discountLimitPercent < 0 || discountLimitPercent > 100) {
      throw new BusinessException("O limite de desconto precisa ficar entre 0% e 100%.");
    }
    return this;
  }

  public boolean exceedsLimit(double total, double discount) {
    BigDecimal given = Money.of(discount);
    if (given.signum() <= 0) {
      return false;
    }
    return given
            .multiply(HUNDRED)
            .compareTo(Money.of(total).multiply(BigDecimal.valueOf(discountLimitPercent)))
        > 0;
  }
}
