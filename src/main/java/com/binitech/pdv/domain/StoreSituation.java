package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.LocalDate;

public enum StoreSituation {
  ACTIVE,
  TRIAL,
  TRIAL_ENDED,
  SUSPENDED;

  public static StoreSituation of(Tenant tenant, boolean paid, LocalDate today) {
    if (tenant.getStatus() != TenantStatus.ACTIVE) {
      return SUSPENDED;
    }
    if (paid || tenant.getTrialEndsAt() == null || PlanCatalog.isFree(tenant.getPlanId())) {
      return ACTIVE;
    }
    return tenant.trialExpired(today) ? TRIAL_ENDED : TRIAL;
  }

  public boolean isOpen() {
    return this == ACTIVE || this == TRIAL;
  }
}
