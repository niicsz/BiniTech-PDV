package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.CheckoutSessionDocument;
import com.binitech.pdv.application.ports.outbound.CheckoutSessionRepositoryPort;
import com.binitech.pdv.utils.enums.BillingCycle;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
public class CheckoutSessionRepositoryAdapter implements CheckoutSessionRepositoryPort {

  private final MongoTemplate mongo;

  public CheckoutSessionRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public void savePix(String checkoutId, PlanChange paid, List<String> invoiceIds) {
    mongo.save(
        CheckoutSessionDocument.builder()
            .id(checkoutId)
            .tenantId(paid.tenantId())
            .billingType("PIX")
            .pendingPlan(paid.planId())
            .pendingExtraUsers(paid.extraUsers())
            .cycle(BillingCycle.orMonthly(paid.cycle()).name())
            .invoiceIds(List.copyOf(invoiceIds))
            .createdAt(Instant.now())
            .build());
  }

  @Override
  public Optional<String> findTenantId(String checkoutId) {
    return find(checkoutId).map(CheckoutSessionDocument::getTenantId);
  }

  @Override
  public Optional<String> findBillingType(String checkoutId) {
    return find(checkoutId).map(CheckoutSessionDocument::getBillingType);
  }

  @Override
  public Optional<List<String>> findInvoiceIds(String checkoutId) {
    return find(checkoutId).map(CheckoutSessionDocument::getInvoiceIds);
  }

  @Override
  public boolean markPaid(String checkoutId) {
    Query unpaid = Query.query(Criteria.where("_id").is(checkoutId).and("paidAt").isNull());
    return mongo
            .updateFirst(
                unpaid, Update.update("paidAt", Instant.now()), CheckoutSessionDocument.class)
            .getModifiedCount()
        > 0;
  }

  @Override
  public void savePlanChange(
      String checkoutId, String tenantId, String planId, int extraUsers, BillingCycle cycle) {
    mongo.save(
        CheckoutSessionDocument.builder()
            .id(checkoutId)
            .tenantId(tenantId)
            .pendingPlan(planId)
            .pendingExtraUsers(extraUsers)
            .cycle(BillingCycle.orMonthly(cycle).name())
            .createdAt(Instant.now())
            .build());
  }

  @Override
  public Optional<PlanChange> findPlanChange(String checkoutId) {
    return find(checkoutId)
        .filter(d -> d.getPendingPlan() != null && d.getTenantId() != null)
        .map(
            d ->
                new PlanChange(
                    d.getTenantId(),
                    d.getPendingPlan(),
                    d.getPendingExtraUsers() == null ? 0 : d.getPendingExtraUsers(),
                    BillingCycle.orMonthly(BillingCycle.fromStored(d.getCycle()))));
  }

  private Optional<CheckoutSessionDocument> find(String checkoutId) {
    return Optional.ofNullable(mongo.findById(checkoutId, CheckoutSessionDocument.class));
  }
}
