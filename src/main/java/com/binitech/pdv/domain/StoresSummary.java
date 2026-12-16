package com.binitech.pdv.domain;

import java.util.List;

public record StoresSummary(List<StoreResult> stores, IncomeStatement total) {

  public static StoresSummary of(List<StoreResult> stores) {
    return new StoresSummary(
        stores, IncomeStatement.sum(stores.stream().map(StoreResult::statement).toList()));
  }

  public record StoreResult(String storeId, String name, IncomeStatement statement) {}
}
