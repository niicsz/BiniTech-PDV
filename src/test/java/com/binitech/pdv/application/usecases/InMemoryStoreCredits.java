package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.StoreCreditRepositoryPort;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.StoreCredit;
import com.binitech.pdv.domain.StoreCreditEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class InMemoryStoreCredits implements StoreCreditRepositoryPort {

  final Map<String, List<StoreCreditEntry>> entries = new HashMap<>();
  final Map<String, String> salesByEntry = new HashMap<>();

  private List<StoreCreditEntry> of(String customerId, String tenantId) {
    return entries.computeIfAbsent(tenantId + ":" + customerId, key -> new ArrayList<>());
  }

  @Override
  public StoreCredit find(String customerId, String tenantId) {
    List<StoreCreditEntry> found = of(customerId, tenantId);
    return new StoreCredit(
        customerId, Money.sum(found.stream().map(StoreCreditEntry::amount)), found);
  }

  @Override
  public boolean apply(String customerId, String tenantId, StoreCreditEntry entry) {
    List<StoreCreditEntry> found = of(customerId, tenantId);
    if (found.stream().anyMatch(e -> e.id().equals(entry.id()))) {
      return true;
    }
    if (entry.isUse() && Money.compare(find(customerId, tenantId).balance(), -entry.amount()) < 0) {
      return false;
    }
    return found.add(entry);
  }

  @Override
  public boolean undo(String customerId, String tenantId, StoreCreditEntry entry) {
    return of(customerId, tenantId).removeIf(e -> e.id().equals(entry.id()));
  }

  @Override
  public void attachSale(String customerId, String tenantId, String entryId, String saleId) {
    salesByEntry.put(entryId, saleId);
  }
}
