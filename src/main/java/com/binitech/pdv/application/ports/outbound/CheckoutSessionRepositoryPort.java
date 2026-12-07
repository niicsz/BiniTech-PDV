package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.utils.enums.BillingCycle;
import java.util.List;
import java.util.Optional;

public interface CheckoutSessionRepositoryPort {
  void savePix(String checkoutId, PlanChange paid, List<String> invoiceIds);

  Optional<String> findTenantId(String checkoutId);

  Optional<String> findBillingType(String checkoutId);

  Optional<List<String>> findInvoiceIds(String checkoutId);

  boolean markPaid(String checkoutId);

  void savePlanChange(
      String checkoutId, String tenantId, String planId, int extraUsers, BillingCycle cycle);

  Optional<PlanChange> findPlanChange(String checkoutId);

  record PlanChange(String tenantId, String planId, int extraUsers, BillingCycle cycle) {}
}
