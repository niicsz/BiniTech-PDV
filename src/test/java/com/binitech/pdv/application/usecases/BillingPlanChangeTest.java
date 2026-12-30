package com.binitech.pdv.application.usecases;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.inbound.BillingUseCasePort.PlanOverview;
import com.binitech.pdv.application.ports.outbound.BillingGatewayException;
import com.binitech.pdv.application.ports.outbound.BillingGatewayPort;
import com.binitech.pdv.application.ports.outbound.BillingGatewayPort.CheckoutSession;
import com.binitech.pdv.application.ports.outbound.CheckoutSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.CheckoutSessionRepositoryPort.PlanChange;
import com.binitech.pdv.application.ports.outbound.InvoiceRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SubscriptionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.Subscription;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.SubscriptionStatus;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BillingPlanChangeTest {

  @Mock private SubscriptionRepositoryPort subscriptions;
  @Mock private InvoiceRepositoryPort invoices;
  @Mock private TenantRepositoryPort tenants;
  @Mock private ProductRepositoryPort products;
  @Mock private UserRepositoryPort users;
  @Mock private BillingGatewayPort asaas;
  @Mock private CheckoutSessionRepositoryPort checkouts;

  private BillingUseCaseImpl billing;
  private Tenant tenant;

  @BeforeEach
  void setUp() {
    billing =
        new BillingUseCaseImpl(
            subscriptions,
            invoices,
            tenants,
            products,
            users,
            new BillingCheckoutSettings("https://www.binitechpdv.com.br", asaas, checkouts));
    tenant = new Tenant();
    tenant.setId("t1");
    tenant.setName("Loja");
    tenant.setPlanId("starter");
    tenant.setStatus(TenantStatus.ACTIVE);
    when(tenants.findById("t1")).thenReturn(Optional.of(tenant));
    when(tenants.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(users.countByTenantIdAndRole("t1", Role.OPERATOR)).thenReturn(1L);
    when(asaas.isConfigured()).thenReturn(true);
  }

  private void cardSubscription() {
    Subscription subscription = new Subscription();
    subscription.setTenantId("t1");
    subscription.setPlanTier("starter");
    subscription.setAsaasSubscriptionId("sub_1");
    subscription.setBillingType("CREDIT_CARD");
    subscription.setStatus(SubscriptionStatus.ACTIVE);
    when(subscriptions.findByTenantId("t1")).thenReturn(Optional.of(subscription));
  }

  @Test
  @DisplayName("Mostra o plano atual, o limite de operadores e o valor do mês")
  void overview() {
    tenant.setExtraUsers(2);
    PlanOverview overview = billing.getPlanOverview("t1");
    assertEquals("starter", overview.currentPlan());
    assertEquals(3, overview.operatorLimit());
    assertEquals(new BigDecimal("159.00"), overview.monthlyAmount());
    assertEquals(3, overview.plans().size());
  }

  @Test
  @DisplayName(
      "Upgrade no cartão abre um checkout com o valor novo e só troca o plano após o pagamento")
  void upgradeWithCardOpensCheckout() {
    cardSubscription();
    when(asaas.createSubscriptionCheckout(
            any(), anyString(), any(), any(), anyString(), anyString()))
        .thenReturn(
            new CheckoutSession("chk_1", "https://asaas.com/checkoutSession/show?id=chk_1"));

    PlanOverview overview = billing.changePlan("t1", "PRO", Role.TENANT_ADMIN);

    assertEquals("starter", overview.currentPlan());
    assertEquals("starter", tenant.getPlanId());
    assertEquals("https://asaas.com/checkoutSession/show?id=chk_1", overview.checkoutUrl());
    verify(asaas)
        .createSubscriptionCheckout(
            eq(tenant),
            eq("Pro"),
            eq(new BigDecimal("149.00")),
            eq(BillingCycle.MONTHLY),
            anyString(),
            anyString());
    verify(checkouts).savePlanChange("chk_1", "t1", "pro", 0, BillingCycle.MONTHLY);
    verify(tenants, never()).save(any());
    verify(subscriptions, never()).save(any());
  }

  @Test
  @DisplayName("Pagamento do checkout troca o plano, liga a assinatura nova e cancela a antiga")
  void paidCheckoutAppliesPlanAndCancelsOld() {
    cardSubscription();
    when(checkouts.findBillingType("chk_1")).thenReturn(Optional.empty());
    when(checkouts.findPlanChange("chk_1"))
        .thenReturn(Optional.of(new PlanChange("t1", "pro", 2, BillingCycle.MONTHLY)));
    when(checkouts.markPaid("chk_1")).thenReturn(true);
    when(subscriptions.save(any())).thenAnswer(inv -> inv.getArgument(0));

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    assertEquals("pro", tenant.getPlanId());
    assertEquals(2, tenant.getExtraUsers());
    ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
    verify(subscriptions, atLeastOnce()).save(saved.capture());
    assertEquals("sub_2", saved.getValue().getAsaasSubscriptionId());
    assertEquals("pro", saved.getValue().getPlanTier());
    verify(asaas).cancelSubscription("sub_1");
  }

  private Subscription paidMonthlyCard(int daysUsed) {
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    Subscription subscription = new Subscription();
    subscription.setTenantId("t1");
    subscription.setPlanTier("starter");
    subscription.setAsaasSubscriptionId("sub_1");
    subscription.setBillingType("CREDIT_CARD");
    subscription.setStatus(SubscriptionStatus.ACTIVE);
    subscription.setCycle(BillingCycle.MONTHLY);
    subscription.setCurrentPeriodStart(today.minusDays(daysUsed));
    subscription.setCurrentPeriodEnd(today.minusDays(daysUsed).plusDays(30));
    subscription.setLastPaymentDate(today.minusDays(daysUsed));
    when(subscriptions.findByTenantId("t1")).thenReturn(Optional.of(subscription));
    when(subscriptions.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(checkouts.findBillingType("chk_1")).thenReturn(Optional.empty());
    when(checkouts.findPlanChange("chk_1"))
        .thenReturn(Optional.of(new PlanChange("t1", "starter", 0, BillingCycle.YEARLY)));
    when(checkouts.markPaid("chk_1")).thenReturn(true);
    return subscription;
  }

  @Test
  @DisplayName("Troca do mensal para o anual vira dias a mais no anual pelo valor não usado")
  void monthlyToYearlyCreditsUnusedValue() {
    Subscription subscription = paidMonthlyCard(1);
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    long yearDays = ChronoUnit.DAYS.between(today, today.plusYears(1));
    long credit =
        new BigDecimal("95.70")
            .multiply(BigDecimal.valueOf(yearDays))
            .divide(new BigDecimal("990"), 0, RoundingMode.FLOOR)
            .longValue();
    LocalDate expectedEnd = today.plusYears(1).plusDays(credit);

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    assertEquals(35, credit);
    assertEquals(BillingCycle.YEARLY, subscription.getCycle());
    assertEquals("sub_2", subscription.getAsaasSubscriptionId());
    assertEquals(today, subscription.getCurrentPeriodStart());
    assertEquals(expectedEnd, subscription.getCurrentPeriodEnd());
    assertEquals(expectedEnd, subscription.getNextBillingDate());
    InOrder order = inOrder(asaas, subscriptions);
    order.verify(asaas).updateNextDueDate("sub_2", expectedEnd);
    order.verify(subscriptions, atLeastOnce()).save(subscription);
    verify(asaas).cancelSubscription("sub_1");
  }

  @Test
  @DisplayName("A assinatura nova nunca é gravada sem a extensão do crédito")
  void newSubscriptionIsWrittenOnlyWithCredit() {
    Subscription subscription = paidMonthlyCard(1);
    List<String> writes = new ArrayList<>();
    when(subscriptions.save(any()))
        .thenAnswer(
            inv -> {
              Subscription s = inv.getArgument(0);
              writes.add(s.getAsaasSubscriptionId() + "|" + s.getCurrentPeriodEnd());
              return s;
            });

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    LocalDate creditedEnd = subscription.getCurrentPeriodEnd();
    assertTrue(creditedEnd.isAfter(LocalDate.now(ZoneId.systemDefault()).plusYears(1)));
    assertEquals(
        List.of("sub_2|" + creditedEnd),
        writes.stream().filter(w -> w.startsWith("sub_2|")).toList());
  }

  @Test
  @DisplayName("Se a gravação falhar depois de mover a data, o Asaas volta para a data normal")
  void failedSaveRestoresAsaasDueDate() {
    paidMonthlyCard(1);
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    when(subscriptions.save(any())).thenThrow(new IllegalStateException("mongo fora"));

    assertThrows(
        IllegalStateException.class,
        () -> billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null));

    InOrder order = inOrder(asaas);
    order.verify(asaas).updateNextDueDate(eq("sub_2"), argThat(d -> d.isAfter(today.plusYears(1))));
    order.verify(asaas).updateNextDueDate("sub_2", today.plusYears(1));
    verify(asaas, never()).cancelSubscription(anyString());
  }

  @Test
  @DisplayName("Pix pago adiantado vale pelos dias restantes e pelo mês já pago")
  void prepaidPixCountsRemainingAndPrepaidDays() {
    Subscription subscription = paidMonthlyCard(1);
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    subscription.setAsaasSubscriptionId(null);
    subscription.setBillingType("PIX");
    subscription.setCurrentPeriodStart(today.plusDays(10));
    subscription.setCurrentPeriodEnd(today.plusDays(40));
    subscription.setLastPaymentDate(today);
    long yearDays = ChronoUnit.DAYS.between(today, today.plusYears(1));
    long credit =
        new BigDecimal("132.00")
            .multiply(BigDecimal.valueOf(yearDays))
            .divide(new BigDecimal("990"), 0, RoundingMode.FLOOR)
            .longValue();

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    assertEquals(48, credit);
    assertEquals(today.plusYears(1).plusDays(credit), subscription.getCurrentPeriodEnd());
    verify(asaas).updateNextDueDate("sub_2", today.plusYears(1).plusDays(credit));
    verify(asaas, never()).cancelSubscription(anyString());
  }

  @Test
  @DisplayName("Período estendido por crédito anterior vale pelos dias que sobram")
  void extendedPeriodCountsAllRemainingDays() {
    Subscription subscription = paidMonthlyCard(1);
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    subscription.setCurrentPeriodEnd(today.plusDays(59));
    long yearDays = ChronoUnit.DAYS.between(today, today.plusYears(1));
    long credit =
        new BigDecimal("194.70")
            .multiply(BigDecimal.valueOf(yearDays))
            .divide(new BigDecimal("990"), 0, RoundingMode.FLOOR)
            .longValue();

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    assertEquals(today.plusYears(1).plusDays(credit), subscription.getCurrentPeriodEnd());
  }

  @Test
  @DisplayName("Assinatura ativa sem pagamento do período atual não gera crédito")
  void noCreditWithoutPaymentForCurrentPeriod() {
    Subscription subscription = paidMonthlyCard(1);
    subscription.setLastPaymentDate(null);

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    assertEquals(
        LocalDate.now(ZoneId.systemDefault()).plusYears(1), subscription.getCurrentPeriodEnd());
    verify(asaas, never()).updateNextDueDate(anyString(), any());
  }

  @Test
  @DisplayName("Aviso do mesmo checkout que perde o markPaid não credita nem muda o Asaas")
  void concurrentWebhookLosingMarkPaidDoesNotCredit() {
    Subscription subscription = paidMonthlyCard(1);
    LocalDate originalEnd = subscription.getCurrentPeriodEnd();
    when(checkouts.markPaid("chk_1")).thenReturn(false);

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    assertEquals(originalEnd, subscription.getCurrentPeriodEnd());
    assertEquals("sub_1", subscription.getAsaasSubscriptionId());
    verify(subscriptions, never()).save(any());
    verify(asaas, never()).updateNextDueDate(anyString(), any());
    verify(asaas, never()).cancelSubscription(anyString());
  }

  @Test
  @DisplayName("Se o Asaas recusar a nova data, a troca vale sem o crédito")
  void creditSkippedWhenAsaasRefusesDate() {
    Subscription subscription = paidMonthlyCard(1);
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    doThrow(new BillingGatewayException("HTTP 400", null))
        .when(asaas)
        .updateNextDueDate(eq("sub_2"), any());

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    assertEquals(BillingCycle.YEARLY, tenant.getBillingCycle());
    assertEquals(today.plusYears(1), subscription.getCurrentPeriodEnd());
    assertEquals(today.plusYears(1), subscription.getNextBillingDate());
    verify(asaas).cancelSubscription("sub_1");
  }

  @Test
  @DisplayName("Período já vencido ou assinatura em atraso não gera crédito")
  void noCreditWithoutPaidDaysLeft() {
    Subscription subscription = paidMonthlyCard(30);
    subscription.setStatus(SubscriptionStatus.PAST_DUE);

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", null);

    assertEquals(
        LocalDate.now(ZoneId.systemDefault()).plusYears(1), subscription.getCurrentPeriodEnd());
    verify(asaas, never()).updateNextDueDate(anyString(), any());
  }

  @Test
  @DisplayName("Aviso com a assinatura antiga não aplica a troca nem cancela nada")
  void checkoutPaidWithOldSubscriptionWaitsForPayment() {
    cardSubscription();
    when(checkouts.findPlanChange("chk_1"))
        .thenReturn(Optional.of(new PlanChange("t1", "pro", 0, BillingCycle.MONTHLY)));

    billing.activateFromCheckoutSession("chk_1", "sub_1", "cus_1", "t1");

    assertEquals("starter", tenant.getPlanId());
    verify(checkouts, never()).markPaid(anyString());
    verify(asaas, never()).cancelSubscription(anyString());
  }

  @Test
  @DisplayName("Aviso repetido do mesmo checkout não troca o plano duas vezes")
  void duplicatedWebhookIsIgnored() {
    cardSubscription();
    when(checkouts.findPlanChange("chk_1"))
        .thenReturn(Optional.of(new PlanChange("t1", "pro", 0, BillingCycle.MONTHLY)));
    when(checkouts.markPaid("chk_1")).thenReturn(false);

    billing.activateFromCheckoutSession("chk_1", "sub_2", "cus_1", "t1");

    assertEquals("starter", tenant.getPlanId());
    verify(asaas, never()).cancelSubscription(anyString());
  }

  @Test
  @DisplayName("Sem assinatura no cartão, só troca o plano e não chama o Asaas")
  void changeWithoutCardSubscription() {
    billing.changePlan("t1", "enterprise", Role.TENANT_ADMIN);
    assertEquals("enterprise", tenant.getPlanId());
    verify(asaas, never())
        .createSubscriptionCheckout(any(), anyString(), any(), any(), anyString(), anyString());
  }

  @Test
  @DisplayName("Downgrade é recusado quando há mais operadores do que o novo plano permite")
  void downgradeBlockedByOperators() {
    tenant.setPlanId("pro");
    when(users.countByTenantIdAndRole("t1", Role.OPERATOR)).thenReturn(3L);
    BusinessException error =
        assertThrows(
            BusinessException.class, () -> billing.changePlan("t1", "starter", Role.TENANT_ADMIN));
    assertTrue(error.getMessage().contains("3 operadores"));
    assertEquals("pro", tenant.getPlanId());
  }

  @Test
  @DisplayName("Downgrade é recusado quando há mais produtos ativos do que o novo plano permite")
  void downgradeBlockedByProducts() {
    tenant.setPlanId("pro");
    when(products.countActiveByTenantId("t1")).thenReturn(5000L);
    BusinessException error =
        assertThrows(
            BusinessException.class, () -> billing.changePlan("t1", "starter", Role.TENANT_ADMIN));
    assertTrue(error.getMessage().contains("5000 produtos ativos"));
    assertEquals("pro", tenant.getPlanId());
  }

  @Test
  @DisplayName("Se o Asaas recusar o checkout, o plano não muda")
  void asaasFailureKeepsPlan() {
    cardSubscription();
    doThrow(new BillingGatewayException("HTTP 400", null))
        .when(asaas)
        .createSubscriptionCheckout(any(), anyString(), any(), any(), anyString(), anyString());
    assertThrows(BusinessException.class, () -> billing.changePlan("t1", "pro", Role.TENANT_ADMIN));
    assertEquals("starter", tenant.getPlanId());
    verify(tenants, never()).save(any());
  }

  @Test
  @DisplayName("Operador não muda plano nem usuários adicionais")
  void operatorCannotChangeBilling() {
    assertThrows(
        PermissionDeniedException.class, () -> billing.changePlan("t1", "pro", Role.OPERATOR));
    assertThrows(
        PermissionDeniedException.class, () -> billing.setExtraUsers("t1", 1, Role.OPERATOR));
  }

  @Test
  @DisplayName("Usuários adicionais somam R$ 30 cada e liberam mais operadores")
  void extraUsersRaiseLimitAndValue() {
    PlanOverview overview = billing.setExtraUsers("t1", 2, Role.TENANT_ADMIN);

    assertEquals(2, tenant.getExtraUsers());
    assertEquals(3, overview.operatorLimit());
    assertEquals(new BigDecimal("159.00"), overview.monthlyAmount());
  }

  @Test
  @DisplayName("No cartão, usuários adicionais passam pelo checkout com o valor novo")
  void extraUsersWithCardOpenCheckout() {
    cardSubscription();
    when(asaas.createSubscriptionCheckout(
            any(), anyString(), any(), any(), anyString(), anyString()))
        .thenReturn(new CheckoutSession("chk_2", "https://asaas.com/c/chk_2"));

    PlanOverview overview = billing.setExtraUsers("t1", 2, Role.TENANT_ADMIN);

    assertEquals(0, tenant.getExtraUsers());
    assertEquals("https://asaas.com/c/chk_2", overview.checkoutUrl());
    verify(asaas)
        .createSubscriptionCheckout(
            eq(tenant),
            anyString(),
            eq(new BigDecimal("159.00")),
            eq(BillingCycle.MONTHLY),
            anyString(),
            anyString());
    verify(checkouts).savePlanChange("chk_2", "t1", "starter", 2, BillingCycle.MONTHLY);
  }

  @Test
  @DisplayName("Não deixa reduzir usuários adicionais abaixo dos operadores em uso")
  void cannotRemoveSeatsInUse() {
    tenant.setExtraUsers(2);
    when(users.countByTenantIdAndRole("t1", Role.OPERATOR)).thenReturn(3L);
    assertThrows(BusinessException.class, () -> billing.setExtraUsers("t1", 1, Role.TENANT_ADMIN));
    assertEquals(2, tenant.getExtraUsers());
  }

  @Test
  @DisplayName("Plano desconhecido é recusado")
  void unknownPlan() {
    assertThrows(
        BusinessException.class, () -> billing.changePlan("t1", "free", Role.TENANT_ADMIN));
  }
}
