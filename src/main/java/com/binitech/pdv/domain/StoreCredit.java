package com.binitech.pdv.domain;

import java.util.List;

public record StoreCredit(String customerId, double balance, List<StoreCreditEntry> entries) {

  public StoreCredit {
    entries = entries == null ? List.of() : List.copyOf(entries);
  }

  public static StoreCredit empty(String customerId) {
    return new StoreCredit(customerId, 0, List.of());
  }
}
