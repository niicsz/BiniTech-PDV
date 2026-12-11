package com.binitech.pdv.application.usecases;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.adapters.outbound.persistence.repository.SpringDataProductRepository;
import com.binitech.pdv.adapters.outbound.persistence.repository.SpringDataUserRepository;
import com.binitech.pdv.application.ports.inbound.BillingUseCasePort;
import com.binitech.pdv.application.ports.inbound.BillingUseCasePort.PlanOverview;
import com.binitech.pdv.application.ports.outbound.CheckoutSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.CheckoutSessionRepositoryPort.PlanChange;
import com.binitech.pdv.application.ports.outbound.InvoiceRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SubscriptionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.config.AsaasGateway;
import com.binitech.pdv.config.AsaasGateway.CheckoutSession;
import com.binitech.pdv.config.BillingAsaasConfig;
import com.binitech.pdv.domain.Invoice;
import com.binitech.pdv.domain.PlanCatalog;
import com.binitech.pdv.domain.Subscription;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.InvoiceStatus;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.SubscriptionStatus;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BillingCycleTest {

  private static final String CHECKOUT_URL = "https://asaas.com/checkoutSession/show?id=chk_1";

  @Mock private SubscriptionRepositoryPort subscriptions;
  @Mock private InvoiceRepositoryPort invoices;
  @Mock private TenantRepositoryPort tenants;
  @Mock private SpringDataProductRepository products;
  @Mock private SpringDataUserRepository users;
  @Mock private AsaasGateway asaas;
  @Mock private CheckoutSessionRepositoryPort checkouts;

  private BillingUseCaseImpl billing;
  private Tenant tenant;
  private final LocalDate today = LocalDate.now(ZoneId.systemDefault());

  @BeforeEach
  void setUp() {
    billing =
        new BillingUseCaseImpl(
            subscriptions,
            invoices,
            tenants,
            products,
            users,
            new BillingAsaasConfig("https://www.binitechpdv.com.br", asaas, checkouts));
    tenant = new Tenant();
    tenant.setId("t1");
    tenant.setName("Loja");
    tenant.setPlanId("starter");
    tenant.setStatus(TenantStatus.ACTIVE);
    when(tenants.findById("t1")).thenReturn(Optional.of(tenant));
    when(tenants.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(subscriptions.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(subscriptions.findByTenantId("t1")).thenReturn(Optional.empty());
    when(users.countByTenantIdAndRole("t1", "OPERATOR")).thenReturn(1L);
    when(invoices.findAllByTenantIdOrderByDueDateDesc("t1")).thenReturn(List.of());
    when(asaas.isConfigured()).thenReturn(true);
    when(asaas.createSubscriptionCheckout(
            any(), anyString(), any(), any(), anyString(), anyString()))
        .thenReturn(new CheckoutSession("chk_1", CHECKOUT_URL));
    when(asaas.createPixCheckout(any(), anyString(), any(), any(), anyString(), anyString()))
        .thenReturn(new CheckoutSession("chk_pix", CHECKOUT_URL));
  }

  private Subscription subscription(String billingType, BillingCycle cycle, LocalDate periodEnd) {
    Subscription subscription = new Subscription();
    subscription.setTenantId("t1");
    subscription.setPlanTier("starter");
    subscription.setBillingType(billingType);
    subscription.setAsaasSubscriptionId("CREDIT_CARD".equals(billingType) ? "sub_1" : null);
    subscription.setStatus(SubscriptionStatus.ACTIVE);
    subscription.setCycle(cycle);
    subscription.setCurrentPeriodEnd(periodEnd);
    subscription.setNextBillingDate(periodEnd);
    when(subscriptions.findByTenantId("t1")).thenReturn(Optional.of(subscription));
    when(subscriptions.findByAsaasSubscriptionId("sub_1")).thenReturn(Optional.of(subscription));
    return subscription;
  }

  @Test
  @DisplayName("Anual custa 10 mensalidades, inclusive os usuários adicionais")
  void yearlyCostsTenMonths() {
    assertEquals(10, PlanCatalog.YEARLY_MONTHS_CHARGED);
    assertEquals(new BigDecimal("990.00"), PlanCatalog.amount("starter", 0, BillingCycle.YEARLY));
    assertEquals(new BigDecimal("1590.00"), PlanCatalog.amount("starter", 2, BillingCycle.YEARLY));
    assertEquals(new BigDecimal("159.00"), PlanCatalog.amount("starter", 2, BillingCycle.MONTHLY));
    assertEquals(new BigDecimal("149.00"), PlanCatalog.amount("pro", 0, null));
  }

  @Test
  @DisplayName("Quem já assina continua no mensal e o resumo mostra os valores do anual")
  void overviewDefaultsToMonthly() {
    tenant.setExtraUsers(1);

    PlanOverview overview = billing.getPlanOverview("t1");

    assertEquals(BillingCycle.MONTHLY, overview.cycle().current());
    assertEquals(new BigDecimal("129.00"), overview.monthlyAmount());
    assertEquals(new BigDecimal("1290.00"), overview.cycle().yearlyAmount());
    assertEquals(new BigDecimal("300.00"), overview.cycle().extraUserYearlyPrice());
    assertEquals(10, overview.cycle().yearlyMonthsCharged());
    assertEquals(new BigDecimal("1490.00"), overview.plans().get(1).yearlyPrice());
    assertNull(overview.cycle().changesAvailableFrom());
    assertEquals(BillingCycle.MONTHLY, new Subscription().getCycle());
  }

  @Test
  @DisplayName("No teste grátis, escolher o anual só muda o ciclo e o checkout sai anual")
  void trialChoosesYearlyThenPaysYearly() {
    PlanOverview overview = billing.changeCycle("t1", "YEARLY", Role.TENANT_ADMIN);

    assertEquals(BillingCycle.YEARLY, tenant.getBillingCycle());
    assertEquals(BillingCycle.YEARLY, overview.cycle().current());
    assertNull(overview.checkoutUrl());

    assertEquals(CHECKOUT_URL, billing.createCheckoutUrl("t1"));
    verify(asaas)
        .createSubscriptionCheckout(
            eq(tenant),
            eq("Starter"),
            eq(new BigDecimal("990.00")),
            eq(BillingCycle.YEARLY),
            anyString(),
            anyString());
    verify(checkouts).savePlanChange("chk_1", "t1", "starter", 0, BillingCycle.YEARLY);
  }

  @Test
  @DisplayName("Assinante mensal no cartão vai para o anual por um checkout novo")
  void cardMonthlyToYearlyOpensCheckout() {
    subscription("CREDIT_CARD", BillingCycle.MONTHLY, today.plusDays(12));

    PlanOverview overview = billing.changeCycle("t1", "yearly", Role.TENANT_ADMIN);

    assertEquals(CHECKOUT_URL, overview.checkoutUrl());
    assertEquals(BillingCycle.MONTHLY, tenant.getBillingCycle());
    verify(asaas)
        .createSubscriptionCheckout(
            eq(tenant),
            eq("Starter"),
            eq(new BigDecimal("990.00")),
            eq(BillingCycle.YEARLY),
            anyString(),
            anyString());
    verify(checkouts).savePlanChange("chk_1", "t1", "starter", 0, BillingCycle.YEARLY);
    verify(tenants, never()).save(any());
  }

  @Test
  @DisplayName("Pago o checkout anual, a loja vira anual por 12 meses e a mensal é cancelada")
  void paidYearlyCheckoutSwitchesCycle() {
    subscription("CREDIT_CARD", BillingCycle.MONTHLY, today.plusDays(12));
    when(checkouts.findBillingType("chk_1")).thenReturn(Optional.empty());
    when(checkouts.findPlanChange("chk_1"))
        .thenReturn(Optional.of(new PlanChange("t1", "starter", 0, BillingCycle.YEARLY)));
    when(checkouts.markPaid("chk_1")).thenReturn(true);

    billing.confirmSubscriptionPayment("pay_1", "sub_2", "cus_1", "chk_1", today);

    assertEquals(BillingCycle.YEARLY, tenant.getBillingCycle());
    ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
    verify(subscriptions, atLeastOnce()).save(saved.capture());
    Subscription annual = saved.getValue();
    assertEquals("sub_2", annual.getAsaasSubscriptionId());
    assertEquals(BillingCycle.YEARLY, annual.getCycle());
    assertEquals(today.plusYears(1), annual.getCurrentPeriodEnd());
    verify(asaas).cancelSubscription("sub_1");
  }

  @Test
  @DisplayName("Primeira assinatura anual no cartão usa o ciclo salvo na sessão do checkout")
  void firstYearlyCardPaymentUsesSessionCycle() {
    when(subscriptions.findByAsaasSubscriptionId("sub_9")).thenReturn(Optional.empty());
    when(checkouts.findTenantId("chk_9")).thenReturn(Optional.of("t1"));
    when(checkouts.findPlanChange("chk_9"))
        .thenReturn(Optional.of(new PlanChange("t1", "starter", 0, BillingCycle.YEARLY)));
    when(checkouts.markPaid("chk_9")).thenReturn(true);

    billing.confirmSubscriptionPayment("pay_9", "sub_9", "cus_9", "chk_9", today);

    ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
    verify(subscriptions, atLeastOnce()).save(saved.capture());
    assertEquals(BillingCycle.YEARLY, saved.getValue().getCycle());
    assertEquals(today.plusYears(1), saved.getValue().getNextBillingDate());
    assertEquals(BillingCycle.YEARLY, tenant.getBillingCycle());
  }

  @Test
  @DisplayName("Com o anual pago, plano, usuários e ciclo só mudam nos últimos 30 dias")
  void yearlyLocksChangesUntilRenewalWindow() {
    LocalDate end = today.plusDays(200);
    tenant.setBillingCycle(BillingCycle.YEARLY);
    subscription("CREDIT_CARD", BillingCycle.YEARLY, end);

    BusinessException cycle =
        assertThrows(
            BusinessException.class, () -> billing.changeCycle("t1", "MONTHLY", Role.TENANT_ADMIN));
    assertThrows(BusinessException.class, () -> billing.changePlan("t1", "pro", Role.TENANT_ADMIN));
    assertThrows(BusinessException.class, () -> billing.setExtraUsers("t1", 1, Role.TENANT_ADMIN));

    assertTrue(cycle.getMessage().contains("liberadas a partir de"));
    assertEquals(end.minusDays(30), billing.getPlanOverview("t1").cycle().changesAvailableFrom());
    assertEquals(end, billing.getPlanOverview("t1").cycle().paidUntil());
    verify(asaas, never())
        .createSubscriptionCheckout(any(), anyString(), any(), any(), anyString(), anyString());
  }

  @Test
  @DisplayName("Nos últimos 30 dias do anual dá para voltar ao mensal")
  void yearlyCanGoBackToMonthlyNearRenewal() {
    tenant.setBillingCycle(BillingCycle.YEARLY);
    subscription("CREDIT_CARD", BillingCycle.YEARLY, today.plusDays(20));

    PlanOverview overview = billing.changeCycle("t1", "MONTHLY", Role.TENANT_ADMIN);

    assertEquals(CHECKOUT_URL, overview.checkoutUrl());
    assertNull(overview.cycle().changesAvailableFrom());
    verify(asaas)
        .createSubscriptionCheckout(
            eq(tenant),
            eq("Starter"),
            eq(new BigDecimal("99.00")),
            eq(BillingCycle.MONTHLY),
            anyString(),
            anyString());
  }

  @Test
  @DisplayName("Pix anual cobra 10 mensalidades e libera 12 meses a partir do fim do período pago")
  void yearlyPixPaysTenMonthsAndGrantsAYear() {
    tenant.setBillingCycle(BillingCycle.YEARLY);

    billing.createPixCheckoutUrl("t1");

    verify(asaas)
        .createPixCheckout(
            eq(tenant),
            eq("Starter"),
            eq(new BigDecimal("990.00")),
            eq(BillingCycle.YEARLY),
            anyString(),
            anyString());
    verify(checkouts)
        .savePix("chk_pix", new PlanChange("t1", "starter", 0, BillingCycle.YEARLY), List.of());

    Subscription current = subscription("PIX", BillingCycle.MONTHLY, today.plusDays(5));
    when(checkouts.findBillingType("chk_pix")).thenReturn(Optional.of("PIX"));
    when(checkouts.findTenantId("chk_pix")).thenReturn(Optional.of("t1"));
    when(checkouts.findPlanChange("chk_pix"))
        .thenReturn(Optional.of(new PlanChange("t1", "starter", 0, BillingCycle.YEARLY)));
    when(checkouts.markPaid("chk_pix")).thenReturn(true);

    Subscription paid =
        billing.activateFromCheckoutSession("chk_pix", null, "cus_1", null).orElseThrow();

    assertEquals(current, paid);
    assertEquals(BillingCycle.YEARLY, paid.getCycle());
    assertEquals(today.plusDays(5), paid.getCurrentPeriodStart());
    assertEquals(today.plusDays(5).plusYears(1), paid.getCurrentPeriodEnd());
  }

  @Test
  @DisplayName("Renovação no cartão avança o período pelo vencimento e ignora aviso repetido")
  void renewalAdvancesPeriodOnce() {
    LocalDate start = today.minusYears(1);
    Subscription annual = subscription("CREDIT_CARD", BillingCycle.YEARLY, today);
    annual.setCurrentPeriodStart(start);
    when(invoices.findByAsaasPaymentId(anyString())).thenReturn(Optional.empty());

    billing.confirmSubscriptionPayment("pay_2", "sub_1", "cus_1", null, today);
    billing.confirmSubscriptionPayment("pay_2", "sub_1", "cus_1", null, today);
    billing.confirmSubscriptionPayment("pay_0", "sub_1", "cus_1", null, start);

    assertEquals(today, annual.getCurrentPeriodStart());
    assertEquals(today.plusYears(1), annual.getCurrentPeriodEnd());
    assertEquals(today.plusYears(1), annual.getNextBillingDate());
    assertEquals(SubscriptionStatus.ACTIVE, annual.getStatus());
  }

  @Test
  @DisplayName("Pix anual com fatura em aberto cobra o ano mais a fatura")
  void yearlyPixAddsOpenInvoice() {
    tenant.setBillingCycle(BillingCycle.YEARLY);
    tenant.setStatus(TenantStatus.BLOCKED);
    Invoice overdue = new Invoice();
    overdue.setStatus(InvoiceStatus.OVERDUE);
    overdue.setAmount(new BigDecimal("99.00"));
    when(invoices.findAllByTenantIdOrderByDueDateDesc("t1")).thenReturn(List.of(overdue));

    billing.createPixCheckoutUrl("t1");

    verify(asaas)
        .createPixCheckout(
            eq(tenant),
            eq("Starter + fatura em aberto"),
            eq(new BigDecimal("1089.00")),
            eq(BillingCycle.YEARLY),
            anyString(),
            anyString());
  }

  @Test
  @DisplayName("Vencimento muito à frente no aviso não estende o período")
  void farDueDateIsIgnored() {
    Subscription annual = subscription("CREDIT_CARD", BillingCycle.YEARLY, today.plusDays(10));
    annual.setCurrentPeriodStart(today.minusYears(1).plusDays(10));
    when(invoices.findByAsaasPaymentId(anyString())).thenReturn(Optional.empty());

    billing.confirmSubscriptionPayment("pay_7", "sub_1", "cus_1", null, today.plusYears(3));

    assertEquals(today.plusDays(10), annual.getCurrentPeriodEnd());
  }

  @Test
  @DisplayName("Pix pago aplica o plano e os usuários do momento em que foi gerado")
  void paidPixAppliesFrozenPlan() {
    tenant.setPlanId("enterprise");
    tenant.setExtraUsers(5);
    Invoice old = new Invoice();
    old.setId("inv_old");
    old.setStatus(InvoiceStatus.OVERDUE);
    Invoice charged = new Invoice();
    charged.setId("inv_1");
    charged.setStatus(InvoiceStatus.OVERDUE);
    when(invoices.findAllByTenantIdOrderByDueDateDesc("t1")).thenReturn(List.of(charged, old));
    when(checkouts.findBillingType("chk_pix")).thenReturn(Optional.of("PIX"));
    when(checkouts.findTenantId("chk_pix")).thenReturn(Optional.of("t1"));
    when(checkouts.markPaid("chk_pix")).thenReturn(true);
    when(checkouts.findPlanChange("chk_pix"))
        .thenReturn(Optional.of(new PlanChange("t1", "pro", 1, BillingCycle.YEARLY)));
    when(checkouts.findInvoiceIds("chk_pix")).thenReturn(Optional.of(List.of("inv_1")));

    Subscription paid =
        billing.activateFromCheckoutSession("chk_pix", null, "cus_1", null).orElseThrow();

    assertEquals("pro", tenant.getPlanId());
    assertEquals(1, tenant.getExtraUsers());
    assertEquals("pro", paid.getPlanTier());
    assertEquals(BillingCycle.YEARLY, paid.getCycle());
    assertEquals(InvoiceStatus.PAID, charged.getStatus());
    assertEquals(InvoiceStatus.OVERDUE, old.getStatus());
  }

  @Test
  @DisplayName("Pix anual pago só aceita pagar o próximo ano nos últimos 30 dias")
  void yearlyPixRenewalWaitsForWindow() {
    tenant.setBillingCycle(BillingCycle.YEARLY);
    subscription("PIX", BillingCycle.YEARLY, today.plusDays(200));

    assertThrows(BusinessException.class, () -> billing.createPixCheckoutUrl("t1"));

    subscription("PIX", BillingCycle.YEARLY, today.plusDays(20));
    billing.createPixCheckoutUrl("t1");
    verify(asaas)
        .createPixCheckout(
            eq(tenant),
            eq("Starter"),
            eq(new BigDecimal("990.00")),
            eq(BillingCycle.YEARLY),
            anyString(),
            anyString());
  }

  @Test
  @DisplayName("Anual com pagamento atrasado continua travado enquanto o ano não acaba")
  void pastDueYearlyStaysLocked() {
    tenant.setBillingCycle(BillingCycle.YEARLY);
    Subscription annual = subscription("CREDIT_CARD", BillingCycle.YEARLY, today.plusDays(200));
    annual.setStatus(SubscriptionStatus.PAST_DUE);

    assertThrows(
        BusinessException.class, () -> billing.changeCycle("t1", "MONTHLY", Role.TENANT_ADMIN));
  }

  @Test
  @DisplayName("Vencimento longe da próxima cobrança esperada não mexe no período")
  void dueDateFarFromExpectedIsIgnored() {
    Subscription annual = subscription("CREDIT_CARD", BillingCycle.YEARLY, today.plusDays(200));
    annual.setCurrentPeriodStart(today.minusDays(165));
    annual.setNextBillingDate(today.plusDays(200));
    when(invoices.findByAsaasPaymentId(anyString())).thenReturn(Optional.empty());

    billing.confirmSubscriptionPayment("pay_8", "sub_1", "cus_1", null, today);

    assertEquals(today.plusDays(200), annual.getCurrentPeriodEnd());
  }

  @Test
  @DisplayName("Vencimento depois do esperado não dá dias a mais: o período parte da data esperada")
  void lateDueDateDoesNotAddDays() {
    Subscription monthly = subscription("CREDIT_CARD", BillingCycle.MONTHLY, today.minusDays(2));
    monthly.setCurrentPeriodStart(today.minusDays(32));
    when(invoices.findByAsaasPaymentId(anyString())).thenReturn(Optional.empty());

    billing.confirmSubscriptionPayment("pay_9", "sub_1", "cus_1", null, today.plusDays(3));

    assertEquals(today.minusDays(2), monthly.getCurrentPeriodStart());
    assertEquals(today.minusDays(2).plusMonths(1), monthly.getCurrentPeriodEnd());
  }

  @Test
  @DisplayName("Assinatura ativa no cartão não abre um segundo checkout por cima")
  void activeCardSubscriptionBlocksNewCheckout() {
    subscription("CREDIT_CARD", BillingCycle.YEARLY, today.plusDays(200));

    assertThrows(BusinessException.class, () -> billing.createCheckoutUrl("t1"));
    assertThrows(BusinessException.class, () -> billing.createPixCheckoutUrl("t1"));
    verify(asaas, never())
        .createPixCheckout(any(), anyString(), any(), any(), anyString(), anyString());
    verify(asaas, never())
        .createSubscriptionCheckout(any(), anyString(), any(), any(), anyString(), anyString());
  }

  @Test
  @DisplayName("Não existe mais geração de fatura mensal que encurtaria o anual para 30 dias")
  void noMonthlyInvoiceGeneration() {
    assertTrue(
        Arrays.stream(BillingUseCasePort.class.getMethods())
            .noneMatch(m -> m.getName().equals("generateMonthlyInvoice")));
  }

  @Test
  @DisplayName("Ciclo inválido, plano cortesia e operador são recusados")
  void invalidCycleRequests() {
    assertThrows(
        BusinessException.class, () -> billing.changeCycle("t1", "WEEKLY", Role.TENANT_ADMIN));
    assertThrows(
        PermissionDeniedException.class, () -> billing.changeCycle("t1", "YEARLY", Role.OPERATOR));
    tenant.setPlanId("free");
    assertThrows(
        BusinessException.class, () -> billing.changeCycle("t1", "YEARLY", Role.TENANT_ADMIN));
  }
}
