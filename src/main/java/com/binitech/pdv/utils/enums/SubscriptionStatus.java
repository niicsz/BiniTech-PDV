package com.binitech.pdv.utils.enums;

public enum SubscriptionStatus {
  PENDING,
  ACTIVE,
  PAST_DUE,
  CANCELLED;

  public boolean keepsAccess() {
    return this == ACTIVE || this == PAST_DUE;
  }
}
