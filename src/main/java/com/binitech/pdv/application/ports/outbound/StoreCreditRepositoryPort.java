package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.StoreCredit;
import com.binitech.pdv.domain.StoreCreditEntry;

public interface StoreCreditRepositoryPort {

  StoreCredit find(String customerId, String tenantId);

  boolean apply(String customerId, String tenantId, StoreCreditEntry entry);

  boolean undo(String customerId, String tenantId, StoreCreditEntry entry);

  void attachSale(String customerId, String tenantId, String entryId, String saleId);
}
