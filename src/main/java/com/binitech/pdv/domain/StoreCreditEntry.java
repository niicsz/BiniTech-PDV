package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.StoreCreditEntryType;
import java.time.Instant;

public record StoreCreditEntry(
    String id,
    StoreCreditEntryType type,
    double amount,
    String saleId,
    String reason,
    Instant at,
    String userId,
    String username) {

  public boolean isUse() {
    return amount < 0;
  }
}
