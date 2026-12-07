package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.Invoice;
import com.binitech.pdv.domain.Subscription;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.Role;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface BillingUseCasePort {

  Subscription createSubscription(String tenantId, String planTier);

  Invoice generateMonthlyInvoice(
      String tenantId, int activeProducts, int monthlySales, int operators);

  Invoice markInvoicePaid(String asaasPaymentId, String asaasSubscriptionId);

  void recordPaymentFailure(String asaasSubscriptionId);

  void blockOverdueTenants(int graceDays);

  List<Invoice> getInvoicesForTenant(String tenantId);

  Optional<Subscription> getSubscriptionForTenant(String tenantId);

  String createCheckoutUrl(String tenantId);

  String createPortalUrl(String tenantId);

  String createPixCheckoutUrl(String tenantId);

  void blockExpiredPixSubscriptions(int graceDays);

  Optional<Subscription> activateFromCheckout(
      String asaasSubscriptionId, String asaasCustomerId, String externalReference);

  Optional<Subscription> activateFromCheckoutSession(
      String checkoutSessionId,
      String asaasSubscriptionId,
      String asaasCustomerId,
      String externalReference);

  void confirmSubscriptionPayment(
      String asaasPaymentId,
      String asaasSubscriptionId,
      String asaasCustomerId,
      String checkoutSessionId,
      LocalDate dueDate);

  Subscription manuallyActivate(String tenantId, PaymentMethod paymentMethod);

  PlanOverview getPlanOverview(String tenantId);

  PlanOverview changePlan(String tenantId, String planId, Role role);

  PlanOverview setExtraUsers(String tenantId, int extraUsers, Role role);

  PlanOverview changeCycle(String tenantId, String cycle, Role role);

  record PlanOption(
      String id,
      int maxProducts,
      int maxSalesPerMonth,
      int maxOperators,
      BigDecimal price,
      BigDecimal yearlyPrice) {}

  record PlanOverview(
      String currentPlan,
      int extraUsers,
      long operatorsInUse,
      int operatorLimit,
      BigDecimal monthlyAmount,
      BigDecimal extraUserPrice,
      boolean recurringCard,
      List<PlanOption> plans,
      LocalDate trialEndsAt,
      boolean paid,
      String checkoutUrl,
      Cycle cycle) {}

  record Cycle(
      BillingCycle current,
      BigDecimal yearlyAmount,
      BigDecimal extraUserYearlyPrice,
      int yearlyMonthsCharged,
      LocalDate paidUntil,
      LocalDate changesAvailableFrom) {}
}
