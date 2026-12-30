package com.binitech.pdv.adapters.inbound.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.binitech.pdv.adapters.inbound.web.AsaasWebhookController.AsaasCheckout;
import com.binitech.pdv.adapters.inbound.web.AsaasWebhookController.AsaasEvent;
import com.binitech.pdv.adapters.inbound.web.AsaasWebhookController.AsaasPayment;
import com.binitech.pdv.adapters.inbound.web.AsaasWebhookController.AsaasSubscription;
import com.binitech.pdv.application.ports.inbound.BillingUseCasePort;
import com.binitech.pdv.application.ports.outbound.BillingGatewayPort;
import com.binitech.pdv.application.ports.outbound.SubscriptionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.domain.Subscription;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.utils.enums.SubscriptionStatus;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class AsaasWebhookControllerTest {

  private static final String TOKEN = "token-seguro-com-mais-de-32-caracteres";

  @Mock private BillingUseCasePort billingUseCase;
  @Mock private BillingGatewayPort billingGateway;
  @Mock private SubscriptionRepositoryPort subscriptionRepository;
  @Mock private TenantRepositoryPort tenantRepository;

  private AsaasWebhookController controller() {
    return new AsaasWebhookController(
        billingUseCase, billingGateway, subscriptionRepository, tenantRepository);
  }

  private AsaasEvent event(
      String type, AsaasCheckout checkout, AsaasPayment payment, AsaasSubscription subscription) {
    return new AsaasEvent("evt_1", type, checkout, payment, subscription);
  }

  @Test
  @DisplayName("Token inválido resulta em 401 e nenhum processamento")
  void invalidToken_shouldReturn401() {
    when(billingGateway.isValidWebhookToken("errado")).thenReturn(false);

    ResponseEntity<Void> response =
        controller()
            .handleWebhook(
                event("CHECKOUT_PAID", new AsaasCheckout("chk", "cus_1", "t1"), null, null),
                "errado");

    assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    verifyNoInteractions(billingUseCase);
  }

  @Test
  @DisplayName("CHECKOUT_PAID ativa a assinatura com o id da assinatura do cliente")
  void checkoutPaid_shouldActivate() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);
    when(billingGateway.findActiveSubscriptionIds("cus_1")).thenReturn(List.of("sub_1"));

    ResponseEntity<Void> response =
        controller()
            .handleWebhook(
                event("CHECKOUT_PAID", new AsaasCheckout("chk", "cus_1", "t1"), null, null), TOKEN);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    verify(billingUseCase).activateFromCheckoutSession("chk", "sub_1", "cus_1", "t1");
  }

  private void boundTo(String subscriptionId, String tenantId) {
    Subscription subscription = new Subscription();
    subscription.setTenantId(tenantId);
    when(subscriptionRepository.findByAsaasSubscriptionId(subscriptionId))
        .thenReturn(Optional.of(subscription));
  }

  private void payCheckout() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);
    controller()
        .handleWebhook(
            event("CHECKOUT_PAID", new AsaasCheckout("chk", "cus_1", "t2"), null, null), TOKEN);
  }

  @Test
  @DisplayName("Com duas lojas do mesmo cliente, usa a assinatura que ainda não é de nenhuma")
  void checkoutPaid_shouldIgnoreSubscriptionsOfOtherStores() {
    when(billingGateway.findActiveSubscriptionIds("cus_1"))
        .thenReturn(List.of("sub_loja1", "sub_nova"));
    boundTo("sub_loja1", "t1");

    payCheckout();

    verify(billingUseCase).activateFromCheckoutSession("chk", "sub_nova", "cus_1", "t2");
  }

  @Test
  @DisplayName("Aviso repetido continua com a assinatura da própria loja, nunca com a da outra")
  void checkoutPaid_shouldNeverBorrowAnotherStoreSubscription() {
    when(billingGateway.findActiveSubscriptionIds("cus_1"))
        .thenReturn(List.of("sub_loja2", "sub_loja1"), List.of("sub_loja1"));
    boundTo("sub_loja2", "t2");
    boundTo("sub_loja1", "t1");

    payCheckout();
    payCheckout();

    verify(billingUseCase).activateFromCheckoutSession("chk", "sub_loja2", "cus_1", "t2");
    verify(billingUseCase).activateFromCheckoutSession("chk", null, "cus_1", "t2");
  }

  @Test
  @DisplayName("PAYMENT_CONFIRMED confirma o pagamento da assinatura")
  void paymentConfirmed_shouldMarkPaid() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);

    controller()
        .handleWebhook(
            event(
                "PAYMENT_CONFIRMED",
                null,
                new AsaasPayment("pay_1", "cus_1", "sub_1", "CREDIT_CARD", "chk", null),
                null),
            TOKEN);

    verify(billingUseCase).confirmSubscriptionPayment("pay_1", "sub_1", "cus_1", "chk", null);
  }

  @Test
  @DisplayName("Renovação repassa o vencimento da cobrança e ignora data inválida")
  void paymentConfirmed_shouldPassDueDate() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);

    controller()
        .handleWebhook(
            event(
                "PAYMENT_CONFIRMED",
                null,
                new AsaasPayment("pay_5", "cus_1", "sub_1", "CREDIT_CARD", null, "2027-12-07"),
                null),
            TOKEN);
    controller()
        .handleWebhook(
            event(
                "PAYMENT_CONFIRMED",
                null,
                new AsaasPayment("pay_6", "cus_1", "sub_1", "CREDIT_CARD", null, "07/12/2027"),
                null),
            TOKEN);

    verify(billingUseCase)
        .confirmSubscriptionPayment("pay_5", "sub_1", "cus_1", null, LocalDate.of(2027, 12, 7));
    verify(billingUseCase).confirmSubscriptionPayment("pay_6", "sub_1", "cus_1", null, null);
  }

  @Test
  @DisplayName("PAYMENT_RECEIVED de cartão é ignorado (já tratado no PAYMENT_CONFIRMED)")
  void paymentReceivedCreditCard_shouldBeIgnored() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);

    controller()
        .handleWebhook(
            event(
                "PAYMENT_RECEIVED",
                null,
                new AsaasPayment("pay_1", "cus_1", "sub_1", "CREDIT_CARD", "chk", null),
                null),
            TOKEN);

    verify(billingUseCase, never()).confirmSubscriptionPayment(any(), any(), any(), any(), any());
  }

  @Test
  @DisplayName("PAYMENT_RECEIVED via Pix confirma o pagamento")
  void paymentReceivedPix_shouldMarkPaid() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);

    controller()
        .handleWebhook(
            event(
                "PAYMENT_RECEIVED",
                null,
                new AsaasPayment("pay_2", "cus_1", "sub_1", "PIX", null, null),
                null),
            TOKEN);

    verify(billingUseCase).confirmSubscriptionPayment("pay_2", "sub_1", "cus_1", null, null);
  }

  @Test
  @DisplayName("PAYMENT_RECEIVED de checkout Pix avulso confirma pela sessão do checkout")
  void paymentReceivedDetachedPix_shouldConfirmByCheckoutSession() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);

    controller()
        .handleWebhook(
            event(
                "PAYMENT_RECEIVED",
                null,
                new AsaasPayment("pay_9", "cus_1", null, "PIX", "chk_pix", null),
                null),
            TOKEN);

    verify(billingUseCase).confirmSubscriptionPayment("pay_9", null, "cus_1", "chk_pix", null);
  }

  @Test
  @DisplayName("PAYMENT_OVERDUE registra falha de pagamento")
  void paymentOverdue_shouldRecordFailure() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);

    controller()
        .handleWebhook(
            event(
                "PAYMENT_OVERDUE",
                null,
                new AsaasPayment("pay_3", "cus_1", "sub_1", "CREDIT_CARD", null, null),
                null),
            TOKEN);

    verify(billingUseCase).recordPaymentFailure("sub_1");
  }

  @Test
  @DisplayName("SUBSCRIPTION_DELETED cancela assinatura e tenant")
  void subscriptionDeleted_shouldCancel() {
    when(billingGateway.isValidWebhookToken(TOKEN)).thenReturn(true);
    Subscription subscription = new Subscription();
    subscription.setTenantId("t1");
    subscription.setStatus(SubscriptionStatus.ACTIVE);
    Tenant tenant = new Tenant();
    tenant.setId("t1");
    tenant.setStatus(TenantStatus.ACTIVE);
    when(subscriptionRepository.findByAsaasSubscriptionId("sub_1"))
        .thenReturn(Optional.of(subscription));
    when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant));

    controller()
        .handleWebhook(
            event("SUBSCRIPTION_DELETED", null, null, new AsaasSubscription("sub_1", "cus_1")),
            TOKEN);

    assertEquals(SubscriptionStatus.CANCELLED, subscription.getStatus());
    assertEquals(TenantStatus.CANCELLED, tenant.getStatus());
    verify(subscriptionRepository).save(subscription);
    verify(tenantRepository).save(tenant);
  }
}
