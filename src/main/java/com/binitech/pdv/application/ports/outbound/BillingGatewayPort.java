package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.utils.enums.BillingCycle;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface BillingGatewayPort {

  boolean isConfigured();

  boolean isValidWebhookToken(String token);

  CheckoutSession createSubscriptionCheckout(
      Tenant tenant,
      String planName,
      BigDecimal value,
      BillingCycle cycle,
      String successUrl,
      String cancelUrl);

  CheckoutSession createPixCheckout(
      Tenant tenant,
      String planName,
      BigDecimal value,
      BillingCycle cycle,
      String successUrl,
      String cancelUrl);

  void cancelSubscription(String subscriptionId);

  void updateNextDueDate(String subscriptionId, LocalDate nextDueDate);

  List<String> findActiveSubscriptionIds(String customerId);

  Optional<String> findOpenPaymentUrl(String subscriptionId);

  record CheckoutSession(String id, String url) {}
}
