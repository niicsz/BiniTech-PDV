package com.binitech.pdv.utils.enums;

import java.time.LocalDate;
import java.util.Locale;

public enum BillingCycle {
  MONTHLY,
  YEARLY;

  private static final int MONTHLY_PERIOD_DAYS = 30;

  public static BillingCycle orMonthly(BillingCycle cycle) {
    return cycle == null ? MONTHLY : cycle;
  }

  public static BillingCycle parse(String value) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Ciclo de cobrança vazio");
    }
    return valueOf(value.trim().toUpperCase(Locale.ROOT));
  }

  public static BillingCycle fromStored(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return parse(value);
    } catch (IllegalArgumentException _) {
      return null;
    }
  }

  public LocalDate nextDue(LocalDate start) {
    return this == YEARLY ? start.plusYears(1) : start.plusMonths(1);
  }

  public LocalDate periodEnd(LocalDate start) {
    return this == YEARLY ? start.plusYears(1) : start.plusDays(MONTHLY_PERIOD_DAYS);
  }
}
