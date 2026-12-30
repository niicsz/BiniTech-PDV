package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.BillingUseCasePort;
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
import com.binitech.pdv.domain.Invoice;
import com.binitech.pdv.domain.PlanCatalog;
import com.binitech.pdv.domain.PlanCatalog.PlanLimits;
import com.binitech.pdv.domain.Subscription;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.InvoiceStatus;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.SubscriptionStatus;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BillingUseCaseImpl implements BillingUseCasePort {

  private static final Logger log = LoggerFactory.getLogger(BillingUseCaseImpl.class);
  private static final String BILLING_PATH = "/billing";
  private static final String BILLING_SUCCESS_PATH = BILLING_PATH + "?status=success";
  private static final String PAYMENT_SUPPORT_MESSAGE =
      "Entre em contato com o suporte para realizar o pagamento.";
  private static final String BILLING_TYPE_PIX = "PIX";
  private static final String BILLING_TYPE_CREDIT_CARD = "CREDIT_CARD";
  private static final int ANNUAL_CHANGE_WINDOW_DAYS = 30;
  private static final int MAX_DUE_DATE_AHEAD_DAYS = 3;
  private static final int RENEWAL_TOLERANCE_DAYS = 7;
  private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

  private final SubscriptionRepositoryPort subscriptionRepository;
  private final InvoiceRepositoryPort invoiceRepository;
  private final TenantRepositoryPort tenantRepository;
  private final ProductRepositoryPort productRepository;
  private final UserRepositoryPort userRepository;
  private final String frontendUrl;
  private final BillingGatewayPort billingGateway;
  private final CheckoutSessionRepositoryPort checkoutSessionRepository;

  public BillingUseCaseImpl(
      SubscriptionRepositoryPort subscriptionRepository,
      InvoiceRepositoryPort invoiceRepository,
      TenantRepositoryPort tenantRepository,
      ProductRepositoryPort productRepository,
      UserRepositoryPort userRepository,
      BillingCheckoutSettings checkoutSettings) {
    this.subscriptionRepository = subscriptionRepository;
    this.invoiceRepository = invoiceRepository;
    this.tenantRepository = tenantRepository;
    this.productRepository = productRepository;
    this.userRepository = userRepository;
    this.frontendUrl = checkoutSettings.frontendUrl();
    this.billingGateway = checkoutSettings.billingGateway();
    this.checkoutSessionRepository = checkoutSettings.checkoutSessionRepository();
  }

  @Override
  public Subscription createSubscription(String tenantId, String planTier) {
    return createSubscription(tenantId, planTier, BillingCycle.MONTHLY);
  }

  private Subscription createSubscription(String tenantId, String planTier, BillingCycle cycle) {
    PlanLimits limits = PlanCatalog.getLimits(planTier);
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
    Subscription subscription =
        subscriptionRepository.findByTenantId(tenantId).orElseGet(Subscription::new);

    subscription.setTenantId(tenantId);
    subscription.setPlanTier(planTier.toLowerCase(Locale.ROOT));
    subscription.setStatus(SubscriptionStatus.ACTIVE);
    subscription.setCycle(cycle);
    subscription.setCurrentPeriodStart(today);
    subscription.setCurrentPeriodEnd(cycle.periodEnd(today));
    subscription.setNextBillingDate(cycle.periodEnd(today));
    subscription.setLastPaymentDate(null);
    subscription.setFailedPaymentCount(0);
    subscription.setCancelledAt(null);
    if (subscription.getCreatedAt() == null) {
      subscription.setCreatedAt(now);
    }
    subscription.setUpdatedAt(now);

    Subscription saved = subscriptionRepository.save(subscription);
    if (log.isInfoEnabled()) {
      log.info(
          "Subscription criada/atualizada: tenantId={} tier={} baseFee={}",
          LogSanitizer.maskId(saved.getTenantId()),
          LogSanitizer.neutralize(saved.getPlanTier()),
          limits.baseMonthlyFee());
    }
    return saved;
  }

  @Override
  public Invoice markInvoicePaid(String asaasPaymentId, String asaasSubscriptionId) {
    return markInvoicePaid(asaasPaymentId, asaasSubscriptionId, null);
  }

  private Invoice markInvoicePaid(
      String asaasPaymentId, String asaasSubscriptionId, LocalDate dueDate) {
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());

    Optional<Subscription> subscriptionOptional =
        hasText(asaasSubscriptionId)
            ? subscriptionRepository.findByAsaasSubscriptionId(asaasSubscriptionId)
            : Optional.empty();
    subscriptionOptional.ifPresent(
        subscription -> {
          subscription.setLastPaymentDate(today);
          subscription.setFailedPaymentCount(0);
          subscription.setStatus(SubscriptionStatus.ACTIVE);
          advancePeriod(subscription, dueDate);
          subscription.setUpdatedAt(now);
          subscriptionRepository.save(subscription);
        });

    Invoice savedInvoice = null;
    Optional<Invoice> invoiceOptional =
        findInvoiceForPaidWebhook(
            asaasPaymentId, subscriptionOptional.map(Subscription::getTenantId).orElse(null));
    if (invoiceOptional.isPresent()) {
      Invoice invoice = invoiceOptional.get();
      if (hasText(asaasPaymentId)) {
        invoice.setAsaasPaymentId(asaasPaymentId);
      }
      invoice.setStatus(InvoiceStatus.PAID);
      invoice.setPaidAt(today);
      invoice.setUpdatedAt(now);
      savedInvoice = invoiceRepository.save(invoice);
    }

    String tenantId = subscriptionOptional.map(Subscription::getTenantId).orElse(null);
    if (tenantId == null && savedInvoice != null) {
      tenantId = savedInvoice.getTenantId();
    }
    if (tenantId != null) {
      unblockTenant(tenantId, now);
    }

    if (log.isInfoEnabled()) {
      log.info(
          "Pagamento de fatura processado: invoiceId={} subscriptionId={}",
          LogSanitizer.maskId(asaasPaymentId),
          LogSanitizer.maskId(asaasSubscriptionId));
    }
    return savedInvoice;
  }

  private static void advancePeriod(Subscription subscription, LocalDate dueDate) {
    LocalDate start = subscription.getCurrentPeriodStart();
    LocalDate expected = subscription.getNextBillingDate();
    LocalDate latestAccepted =
        LocalDate.now(ZoneId.systemDefault()).plusDays(MAX_DUE_DATE_AHEAD_DAYS);
    if (dueDate == null
        || dueDate.isAfter(latestAccepted)
        || (start != null && !dueDate.isAfter(start))
        || (expected != null
            && Math.abs(ChronoUnit.DAYS.between(expected, dueDate)) > RENEWAL_TOLERANCE_DAYS)) {
      return;
    }
    LocalDate newStart = expected != null && expected.isBefore(dueDate) ? expected : dueDate;
    LocalDate end = subscription.getCycle().nextDue(newStart);
    subscription.setCurrentPeriodStart(newStart);
    subscription.setCurrentPeriodEnd(end);
    subscription.setNextBillingDate(end);
  }

  @Override
  public void recordPaymentFailure(String asaasSubscriptionId) {
    Subscription subscription =
        subscriptionRepository
            .findByAsaasSubscriptionId(asaasSubscriptionId)
            .orElseThrow(
                () ->
                    new ResourceNotFoundException(
                        "Subscription", "asaasSubscriptionId", asaasSubscriptionId));
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());

    subscription.setFailedPaymentCount(subscription.getFailedPaymentCount() + 1);
    subscription.setStatus(SubscriptionStatus.PAST_DUE);
    subscription.setUpdatedAt(now);
    subscriptionRepository.save(subscription);

    findLatestInvoiceByTenantAndStatuses(subscription.getTenantId(), InvoiceStatus.PENDING)
        .ifPresent(
            invoice -> {
              invoice.setStatus(InvoiceStatus.OVERDUE);
              invoice.setUpdatedAt(now);
              invoiceRepository.save(invoice);
            });

    log.warn(
        "Falha de pagamento registrada: subscriptionId={} tentativas={}",
        LogSanitizer.maskId(asaasSubscriptionId),
        subscription.getFailedPaymentCount());
  }

  @Override
  public void blockOverdueTenants(int graceDays) {
    LocalDate cutoffDate = LocalDate.now(ZoneId.systemDefault()).minusDays(graceDays);
    Set<String> processedTenantIds = new HashSet<>();

    for (Invoice invoice : invoiceRepository.findOverdueInvoicesBefore(cutoffDate)) {
      if (!processedTenantIds.add(invoice.getTenantId())) {
        continue;
      }
      tenantRepository
          .findById(invoice.getTenantId())
          .ifPresent(
              tenant -> {
                if (tenant.getStatus() == TenantStatus.ACTIVE) {
                  tenant.setStatus(TenantStatus.BLOCKED);
                  tenant.setBlockedAt(LocalDate.now(ZoneId.systemDefault()));
                  tenant.setBlockReason("Fatura vencida");
                  tenant.setUpdatedAt(LocalDateTime.now(ZoneId.systemDefault()));
                  tenantRepository.save(tenant);
                  log.warn(
                      "Tenant bloqueado por inadimplência: tenantId={} invoiceId={}",
                      LogSanitizer.maskId(tenant.getId()),
                      LogSanitizer.maskId(invoice.getId()));
                }
              });
    }
  }

  @Override
  public List<Invoice> getInvoicesForTenant(String tenantId) {
    return invoiceRepository.findAllByTenantIdOrderByDueDateDesc(tenantId);
  }

  @Override
  public Optional<Subscription> getSubscriptionForTenant(String tenantId) {
    Optional<Subscription> existing = subscriptionRepository.findByTenantId(tenantId);
    if (existing.isPresent()) {
      return existing;
    }
    return tenantRepository
        .findById(tenantId)
        .filter(tenant -> hasText(tenant.getPlanId()))
        .map(this::pendingSubscriptionFor);
  }

  private Subscription pendingSubscriptionFor(Tenant tenant) {
    Subscription pending = new Subscription();
    pending.setTenantId(tenant.getId());
    pending.setPlanTier(tenant.getPlanId().toLowerCase(Locale.ROOT));
    pending.setCycle(tenant.getBillingCycle());
    pending.setStatus(
        PlanCatalog.isFree(tenant.getPlanId())
            ? SubscriptionStatus.ACTIVE
            : SubscriptionStatus.PENDING);
    pending.setCreatedAt(tenant.getCreatedAt());
    pending.setUpdatedAt(tenant.getUpdatedAt());
    return pending;
  }

  @Override
  public String createCheckoutUrl(String tenantId) {
    Tenant tenant = findTenant(tenantId);
    if (PlanCatalog.isFree(tenant.getPlanId())) {
      throw new BusinessException("Plano cortesia não requer pagamento.");
    }
    ensureNoActiveCardSubscription(tenantId);
    ensureOutsideAnnualLock(tenantId);
    if (!billingGateway.isConfigured()) {
      throw new BusinessException(
          "Pagamento online indisponível no momento. " + PAYMENT_SUPPORT_MESSAGE);
    }
    String baseUrl = stripTrailingSlash(frontendUrl);
    String successUrl = baseUrl + BILLING_SUCCESS_PATH;
    String cancelUrl = baseUrl + BILLING_PATH;
    BillingCycle cycle = tenant.getBillingCycle();
    try {
      CheckoutSession checkout =
          billingGateway.createSubscriptionCheckout(
              tenant,
              capitalize(tenant.getPlanId()),
              PlanCatalog.amount(tenant.getPlanId(), tenant.getExtraUsers(), cycle),
              cycle,
              successUrl,
              cancelUrl);
      checkoutSessionRepository.savePlanChange(
          checkout.id(),
          tenant.getId(),
          tenant.getPlanId().toLowerCase(Locale.ROOT),
          tenant.getExtraUsers(),
          cycle);
      return checkout.url();
    } catch (BillingGatewayException e) {
      log.error(
          "Falha ao criar checkout no Asaas: tenantId={} error={}",
          LogSanitizer.maskId(tenantId),
          e.getMessage());
      throw new BusinessException(
          "Não foi possível iniciar o pagamento. " + PAYMENT_SUPPORT_MESSAGE);
    }
  }

  @Override
  public String createPixCheckoutUrl(String tenantId) {
    Tenant tenant = findTenant(tenantId);
    if (PlanCatalog.isFree(tenant.getPlanId())) {
      throw new BusinessException("Plano cortesia não requer pagamento.");
    }
    if (!billingGateway.isConfigured()) {
      throw new BusinessException(
          "Pagamento via Pix indisponível no momento. " + PAYMENT_SUPPORT_MESSAGE);
    }
    ensureNoActiveCardSubscription(tenantId);
    ensureOutsideAnnualLock(tenantId);
    BillingCycle cycle = tenant.getBillingCycle();
    List<Invoice> open = openInvoices(tenantId);
    BigDecimal openTotal =
        open.stream()
            .map(Invoice::getAmount)
            .filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    String planName = capitalize(tenant.getPlanId());
    BigDecimal amount;
    if (cycle == BillingCycle.YEARLY) {
      amount = PlanCatalog.amount(tenant.getPlanId(), tenant.getExtraUsers(), cycle).add(openTotal);
      planName = open.isEmpty() ? planName : planName + " + fatura em aberto";
    } else {
      amount =
          open.isEmpty()
              ? PlanCatalog.monthlyAmount(tenant.getPlanId(), tenant.getExtraUsers())
              : openTotal;
    }
    String baseUrl = stripTrailingSlash(frontendUrl);
    try {
      CheckoutSession checkout =
          billingGateway.createPixCheckout(
              tenant,
              planName,
              amount,
              cycle,
              baseUrl + BILLING_SUCCESS_PATH,
              baseUrl + BILLING_PATH);
      checkoutSessionRepository.savePix(
          checkout.id(),
          new PlanChange(
              tenant.getId(),
              tenant.getPlanId().toLowerCase(Locale.ROOT),
              tenant.getExtraUsers(),
              cycle),
          open.stream().map(Invoice::getId).filter(Objects::nonNull).toList());
      return checkout.url();
    } catch (BillingGatewayException e) {
      log.error(
          "Falha ao criar checkout Pix no Asaas: tenantId={} error={}",
          LogSanitizer.maskId(tenantId),
          e.getMessage());
      throw new BusinessException("Não foi possível gerar o Pix. " + PAYMENT_SUPPORT_MESSAGE);
    }
  }

  @Override
  public void blockExpiredPixSubscriptions(int graceDays) {
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    LocalDate cutoffDate = today.minusDays(graceDays);
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
    for (Subscription subscription :
        subscriptionRepository.findAllByStatus(SubscriptionStatus.ACTIVE)) {
      if (!BILLING_TYPE_PIX.equals(subscription.getBillingType())
          || subscription.getCurrentPeriodEnd() == null
          || !subscription.getCurrentPeriodEnd().isBefore(cutoffDate)) {
        continue;
      }
      subscription.setStatus(SubscriptionStatus.PAST_DUE);
      subscription.setUpdatedAt(now);
      subscriptionRepository.save(subscription);
      tenantRepository
          .findById(subscription.getTenantId())
          .filter(tenant -> tenant.getStatus() == TenantStatus.ACTIVE)
          .ifPresent(
              tenant -> {
                tenant.setStatus(TenantStatus.BLOCKED);
                tenant.setBlockedAt(today);
                tenant.setBlockReason("Mensalidade via Pix vencida");
                tenant.setUpdatedAt(now);
                tenantRepository.save(tenant);
                log.warn(
                    "Tenant bloqueado por mensalidade Pix vencida: tenantId={}",
                    LogSanitizer.maskId(tenant.getId()));
              });
    }
  }

  @Override
  public String createPortalUrl(String tenantId) {
    Subscription subscription =
        subscriptionRepository
            .findByTenantId(tenantId)
            .orElseThrow(
                () -> new BusinessException("Nenhuma assinatura encontrada para gerenciar."));
    if (!hasText(subscription.getAsaasSubscriptionId())) {
      throw new BusinessException(
          "Assinatura ainda não vinculada ao pagamento online. " + PAYMENT_SUPPORT_MESSAGE);
    }
    if (!billingGateway.isConfigured()) {
      throw new BusinessException(
          "Gestão de assinatura indisponível no momento. " + PAYMENT_SUPPORT_MESSAGE);
    }
    Optional<String> invoiceUrl;
    try {
      invoiceUrl = billingGateway.findOpenPaymentUrl(subscription.getAsaasSubscriptionId());
    } catch (BillingGatewayException e) {
      log.error(
          "Falha ao consultar faturas no Asaas: tenantId={} error={}",
          LogSanitizer.maskId(tenantId),
          e.getMessage());
      throw new BusinessException(
          "Não foi possível abrir a fatura da assinatura. " + PAYMENT_SUPPORT_MESSAGE);
    }
    return invoiceUrl.orElseThrow(
        () -> new BusinessException("Nenhuma fatura em aberto no momento."));
  }

  @Override
  public void confirmSubscriptionPayment(
      String asaasPaymentId,
      String asaasSubscriptionId,
      String asaasCustomerId,
      String checkoutSessionId,
      LocalDate dueDate) {
    boolean knownSubscription =
        hasText(asaasSubscriptionId)
            && subscriptionRepository.findByAsaasSubscriptionId(asaasSubscriptionId).isPresent();
    if (!knownSubscription && hasText(checkoutSessionId)) {
      activateFromCheckoutSession(checkoutSessionId, asaasSubscriptionId, asaasCustomerId, null);
      return;
    }
    markInvoicePaid(asaasPaymentId, asaasSubscriptionId, dueDate);
  }

  @Override
  public Optional<Subscription> activateFromCheckoutSession(
      String checkoutSessionId,
      String asaasSubscriptionId,
      String asaasCustomerId,
      String externalReference) {
    if (isPixCheckout(checkoutSessionId)) {
      return activateFromPixCheckout(checkoutSessionId);
    }
    Optional<PlanChange> planChange =
        hasText(checkoutSessionId)
            ? checkoutSessionRepository.findPlanChange(checkoutSessionId)
            : Optional.empty();
    if (planChange.isPresent()) {
      return applyPaidPlanChange(
          checkoutSessionId, planChange.get(), asaasSubscriptionId, asaasCustomerId);
    }
    if (hasText(asaasSubscriptionId)) {
      Optional<Subscription> existing =
          subscriptionRepository.findByAsaasSubscriptionId(asaasSubscriptionId);
      if (existing.isPresent()) {
        return existing;
      }
    }
    String tenantId =
        hasText(externalReference)
            ? externalReference
            : Optional.ofNullable(checkoutSessionId)
                .flatMap(checkoutSessionRepository::findTenantId)
                .orElse(null);
    return activateCardSubscription(asaasSubscriptionId, asaasCustomerId, tenantId, null, null);
  }

  private boolean isPixCheckout(String checkoutSessionId) {
    return hasText(checkoutSessionId)
        && checkoutSessionRepository
            .findBillingType(checkoutSessionId)
            .filter(BILLING_TYPE_PIX::equals)
            .isPresent();
  }

  private Optional<Subscription> activateFromPixCheckout(String checkoutSessionId) {
    Optional<Tenant> tenantOptional =
        checkoutSessionRepository
            .findTenantId(checkoutSessionId)
            .flatMap(tenantRepository::findById);
    if (tenantOptional.isEmpty()) {
      log.warn("Checkout Pix pago sem tenant identificável; ativação ignorada.");
      return Optional.empty();
    }
    Tenant tenant = tenantOptional.get();
    if (!checkoutSessionRepository.markPaid(checkoutSessionId)) {
      return subscriptionRepository.findByTenantId(tenant.getId());
    }
    Optional<PlanChange> paid = checkoutSessionRepository.findPlanChange(checkoutSessionId);
    BillingCycle cycle = paid.map(PlanChange::cycle).orElse(BillingCycle.MONTHLY);

    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
    paid.ifPresent(
        p -> {
          tenant.setPlanId(p.planId());
          tenant.setExtraUsers(p.extraUsers());
          tenant.setBillingCycle(p.cycle());
          tenant.setUpdatedAt(now);
          tenantRepository.save(tenant);
        });
    Subscription subscription =
        subscriptionRepository.findByTenantId(tenant.getId()).orElseGet(Subscription::new);
    LocalDate periodEnd = subscription.getCurrentPeriodEnd();
    LocalDate periodStart =
        subscription.getStatus() == SubscriptionStatus.ACTIVE
                && periodEnd != null
                && periodEnd.isAfter(today)
            ? periodEnd
            : today;

    subscription.setTenantId(tenant.getId());
    subscription.setPlanTier(tenant.getPlanId().toLowerCase(Locale.ROOT));
    subscription.setBillingType(BILLING_TYPE_PIX);
    subscription.setCycle(cycle);
    subscription.setStatus(SubscriptionStatus.ACTIVE);
    subscription.setCurrentPeriodStart(periodStart);
    subscription.setCurrentPeriodEnd(cycle.periodEnd(periodStart));
    subscription.setNextBillingDate(cycle.periodEnd(periodStart));
    subscription.setLastPaymentDate(today);
    subscription.setFailedPaymentCount(0);
    subscription.setCancelledAt(null);
    if (subscription.getCreatedAt() == null) {
      subscription.setCreatedAt(now);
    }
    subscription.setUpdatedAt(now);
    Subscription saved = subscriptionRepository.save(subscription);

    Optional<List<String>> paidInvoices =
        checkoutSessionRepository.findInvoiceIds(checkoutSessionId);
    if (paidInvoices.isPresent()) {
      settleInvoices(tenant.getId(), paidInvoices.get(), today, now);
    } else {
      settleOpenInvoices(tenant.getId(), today, now);
    }
    keepCycle(tenant, cycle);
    activateTenant(tenant, now);

    if (log.isInfoEnabled()) {
      log.info(
          "Pagamento via Pix confirmado: tenantId={} validaAte={}",
          LogSanitizer.maskId(tenant.getId()),
          saved.getCurrentPeriodEnd());
    }
    return Optional.of(saved);
  }

  @Override
  public Optional<Subscription> activateFromCheckout(
      String asaasSubscriptionId, String asaasCustomerId, String externalReference) {
    return activateCardSubscription(
        asaasSubscriptionId, asaasCustomerId, externalReference, null, null);
  }

  private Optional<Subscription> activateCardSubscription(
      String asaasSubscriptionId,
      String asaasCustomerId,
      String externalReference,
      BillingCycle paidCycle,
      LocalDate creditedPeriodEnd) {
    if (!hasText(externalReference)) {
      log.warn("Checkout pago sem tenant identificável; ativação ignorada.");
      return Optional.empty();
    }
    Optional<Tenant> tenantOptional = tenantRepository.findById(externalReference);
    if (tenantOptional.isEmpty()) {
      log.warn(
          "Tenant do checkout não encontrado: externalReference={}",
          LogSanitizer.maskId(externalReference));
      return Optional.empty();
    }

    Tenant tenant = tenantOptional.get();
    String planTier = tenant.getPlanId();
    BillingCycle cycle = paidCycle != null ? paidCycle : tenant.getBillingCycle();

    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
    Subscription subscription = createSubscription(tenant.getId(), planTier, cycle);
    if (creditedPeriodEnd != null) {
      subscription.setCurrentPeriodEnd(creditedPeriodEnd);
      subscription.setNextBillingDate(creditedPeriodEnd);
    }
    if (hasText(asaasSubscriptionId)) {
      subscription.setAsaasSubscriptionId(asaasSubscriptionId);
    }
    if (hasText(asaasCustomerId)) {
      subscription.setAsaasCustomerId(asaasCustomerId);
    }
    subscription.setBillingType(BILLING_TYPE_CREDIT_CARD);
    subscription.setLastPaymentDate(today);
    subscription.setUpdatedAt(now);
    Subscription saved = subscriptionRepository.save(subscription);

    keepCycle(tenant, cycle);
    activateTenant(tenant, now);

    log.info(
        "Assinatura ativada via checkout: tenantId={} subscriptionId={}",
        LogSanitizer.maskId(tenant.getId()),
        LogSanitizer.maskId(asaasSubscriptionId));
    return Optional.of(saved);
  }

  @Override
  public Subscription manuallyActivate(String tenantId, PaymentMethod paymentMethod) {
    if (paymentMethod != PaymentMethod.CASH && paymentMethod != PaymentMethod.PIX) {
      throw new BusinessException(
          "A liberação manual aceita somente pagamento em dinheiro ou Pix.");
    }
    Tenant tenant = findTenant(tenantId);
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());

    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    Subscription subscription = createSubscription(tenantId, tenant.getPlanId());
    subscription.setBillingType(null);
    subscription.setLastPaymentDate(today);
    subscription.setUpdatedAt(now);
    Subscription saved = subscriptionRepository.save(subscription);

    settleOpenInvoices(tenantId, today, now);
    keepCycle(tenant, BillingCycle.MONTHLY);
    activateTenant(tenant, now);

    log.info(
        "Assinatura ativada manualmente: tenantId={} paymentMethod={}",
        LogSanitizer.maskId(tenant.getId()),
        paymentMethod);
    return saved;
  }

  private Tenant findTenant(String tenantId) {
    return tenantRepository
        .findById(tenantId)
        .orElseThrow(() -> new ResourceNotFoundException("Tenant", "id", tenantId));
  }

  private List<Invoice> openInvoices(String tenantId) {
    return invoiceRepository.findAllByTenantIdOrderByDueDateDesc(tenantId).stream()
        .filter(
            invoice ->
                invoice.getStatus() == InvoiceStatus.PENDING
                    || invoice.getStatus() == InvoiceStatus.OVERDUE)
        .toList();
  }

  private void settleInvoices(
      String tenantId, List<String> invoiceIds, LocalDate today, LocalDateTime now) {
    markPaid(
        openInvoices(tenantId).stream()
            .filter(invoice -> invoiceIds.contains(invoice.getId()))
            .toList(),
        today,
        now);
  }

  private void settleOpenInvoices(String tenantId, LocalDate today, LocalDateTime now) {
    markPaid(openInvoices(tenantId), today, now);
  }

  private void markPaid(List<Invoice> invoices, LocalDate today, LocalDateTime now) {
    for (Invoice invoice : invoices) {
      invoice.setStatus(InvoiceStatus.PAID);
      invoice.setPaidAt(today);
      invoice.setUpdatedAt(now);
      invoiceRepository.save(invoice);
    }
  }

  private void keepCycle(Tenant tenant, BillingCycle cycle) {
    if (tenant.getBillingCycle() == cycle) {
      return;
    }
    tenant.setBillingCycle(cycle);
    tenant.setUpdatedAt(LocalDateTime.now(ZoneId.systemDefault()));
    tenantRepository.save(tenant);
  }

  private void unblockTenant(String tenantId, LocalDateTime now) {
    tenantRepository
        .findById(tenantId)
        .ifPresent(
            tenant -> {
              if (tenant.getStatus() == TenantStatus.BLOCKED) {
                tenant.setStatus(TenantStatus.ACTIVE);
                tenant.setBlockedAt(null);
                tenant.setBlockReason(null);
                tenant.setUpdatedAt(now);
                tenantRepository.save(tenant);
              }
            });
  }

  private void activateTenant(Tenant tenant, LocalDateTime now) {
    if (tenant.getStatus() == TenantStatus.ACTIVE) {
      return;
    }
    tenant.setStatus(TenantStatus.ACTIVE);
    tenant.setBlockedAt(null);
    tenant.setBlockReason(null);
    tenant.setUpdatedAt(now);
    tenantRepository.save(tenant);
  }

  private String stripTrailingSlash(String value) {
    if (value == null) {
      return "";
    }
    return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }

  private Optional<Invoice> findInvoiceForPaidWebhook(String asaasPaymentId, String tenantId) {
    if (hasText(asaasPaymentId)) {
      Optional<Invoice> byPaymentId = invoiceRepository.findByAsaasPaymentId(asaasPaymentId);
      if (byPaymentId.isPresent()) {
        return byPaymentId;
      }
    }
    if (hasText(tenantId)) {
      return findLatestInvoiceByTenantAndStatuses(
          tenantId, InvoiceStatus.PENDING, InvoiceStatus.OVERDUE);
    }
    return Optional.empty();
  }

  private Optional<Invoice> findLatestInvoiceByTenantAndStatuses(
      String tenantId, InvoiceStatus... statuses) {
    Set<InvoiceStatus> acceptedStatuses = Set.of(statuses);
    return invoiceRepository.findAllByTenantIdOrderByDueDateDesc(tenantId).stream()
        .filter(invoice -> acceptedStatuses.contains(invoice.getStatus()))
        .findFirst();
  }

  private String capitalize(String value) {
    if (!hasText(value)) {
      return value;
    }
    return value.substring(0, 1).toUpperCase(Locale.ROOT)
        + value.substring(1).toLowerCase(Locale.ROOT);
  }

  private static boolean hasText(String value) {
    return value != null && !value.isBlank();
  }

  @Override
  public PlanOverview getPlanOverview(String tenantId) {
    return overview(findTenant(tenantId));
  }

  @Override
  public PlanOverview changePlan(String tenantId, String planId, Role role) {
    ensureBillingManager(role);
    Tenant tenant = findTenant(tenantId);
    String target = planId == null ? "" : planId.trim().toLowerCase(Locale.ROOT);
    if (!PlanCatalog.PAID_PLANS.contains(target)) {
      throw new BusinessException("Escolha um dos planos: Starter, Pro ou Enterprise.");
    }
    if (PlanCatalog.isFree(tenant.getPlanId())) {
      throw new BusinessException("O plano cortesia não pode ser alterado por aqui.");
    }
    if (target.equalsIgnoreCase(tenant.getPlanId())) {
      return overview(tenant);
    }
    ensureOutsideAnnualLock(tenantId);
    long operators = operatorsInUse(tenantId);
    int newLimit = PlanCatalog.operatorLimit(target, tenant.getExtraUsers());
    if (operators > newLimit) {
      throw new BusinessException(
          "Você tem "
              + operators
              + " operadores e o plano "
              + capitalize(target)
              + " permite "
              + newLimit
              + ". Desative operadores ou contrate usuários adicionais antes de mudar.");
    }
    int productLimit = PlanCatalog.getLimits(target).maxProducts();
    long activeProducts = productRepository.countActiveByTenantId(tenantId);
    if (activeProducts > productLimit) {
      throw new BusinessException(
          "Você tem "
              + activeProducts
              + " produtos ativos e o plano "
              + capitalize(target)
              + " permite "
              + productLimit
              + ". Inative produtos antes de mudar.");
    }
    if (recurringCardSubscription(tenantId).isPresent()) {
      return startCardPlanChange(tenant, target, tenant.getExtraUsers(), tenant.getBillingCycle());
    }
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
    tenant.setPlanId(target);
    tenant.setUpdatedAt(now);
    tenantRepository.save(tenant);
    subscriptionRepository
        .findByTenantId(tenantId)
        .ifPresent(
            subscription -> {
              subscription.setPlanTier(target);
              subscription.setUpdatedAt(now);
              subscriptionRepository.save(subscription);
            });
    if (log.isInfoEnabled()) {
      log.info(
          "Plano alterado: tenantId={} plano={}",
          LogSanitizer.maskId(tenantId),
          LogSanitizer.neutralize(target));
    }
    return overview(tenant);
  }

  @Override
  public PlanOverview setExtraUsers(String tenantId, int extraUsers, Role role) {
    ensureBillingManager(role);
    Tenant tenant = findTenant(tenantId);
    if (PlanCatalog.isFree(tenant.getPlanId())) {
      throw new BusinessException("O plano cortesia já tem usuários ilimitados.");
    }
    if (extraUsers < 0 || extraUsers > PlanCatalog.MAX_EXTRA_USERS) {
      throw new BusinessException(
          "Escolha de 0 a " + PlanCatalog.MAX_EXTRA_USERS + " usuários adicionais.");
    }
    long operators = operatorsInUse(tenantId);
    int newLimit = PlanCatalog.operatorLimit(tenant.getPlanId(), extraUsers);
    if (operators > newLimit) {
      throw new BusinessException(
          "Você tem "
              + operators
              + " operadores ativos. Desative operadores antes de reduzir os usuários adicionais.");
    }
    if (extraUsers == tenant.getExtraUsers()) {
      return overview(tenant);
    }
    ensureOutsideAnnualLock(tenantId);
    if (recurringCardSubscription(tenantId).isPresent()) {
      return startCardPlanChange(tenant, tenant.getPlanId(), extraUsers, tenant.getBillingCycle());
    }
    tenant.setExtraUsers(extraUsers);
    tenant.setUpdatedAt(LocalDateTime.now(ZoneId.systemDefault()));
    tenantRepository.save(tenant);
    if (log.isInfoEnabled()) {
      log.info(
          "Usuários adicionais alterados: tenantId={} quantidade={}",
          LogSanitizer.maskId(tenantId),
          extraUsers);
    }
    return overview(tenant);
  }

  private PlanOverview overview(Tenant tenant) {
    return overview(tenant, null);
  }

  private PlanOverview overview(Tenant tenant, String checkoutUrl) {
    String plan = tenant.getPlanId() == null ? "" : tenant.getPlanId().toLowerCase(Locale.ROOT);
    boolean free = PlanCatalog.isFree(plan);
    Optional<Subscription> subscription = subscriptionRepository.findByTenantId(tenant.getId());
    List<PlanOption> options =
        PlanCatalog.PAID_PLANS.stream()
            .map(
                id -> {
                  PlanLimits limits = PlanCatalog.getLimits(id);
                  return new PlanOption(
                      id,
                      limits.maxProducts(),
                      limits.maxSalesPerMonth(),
                      limits.maxOperators(),
                      limits.baseMonthlyFee(),
                      PlanCatalog.perCycle(limits.baseMonthlyFee(), BillingCycle.YEARLY));
                })
            .toList();
    Cycle cycle =
        new Cycle(
            tenant.getBillingCycle(),
            free
                ? BigDecimal.ZERO
                : PlanCatalog.amount(plan, tenant.getExtraUsers(), BillingCycle.YEARLY),
            PlanCatalog.perCycle(PlanCatalog.EXCESS_PER_OPERATOR, BillingCycle.YEARLY),
            PlanCatalog.YEARLY_MONTHS_CHARGED,
            subscription
                .filter(s -> s.getStatus() == SubscriptionStatus.ACTIVE)
                .map(Subscription::getCurrentPeriodEnd)
                .orElse(null),
            annualLockUntil(subscription).orElse(null));
    return new PlanOverview(
        plan,
        tenant.getExtraUsers(),
        operatorsInUse(tenant.getId()),
        free ? Integer.MAX_VALUE : PlanCatalog.operatorLimit(plan, tenant.getExtraUsers()),
        free ? BigDecimal.ZERO : PlanCatalog.monthlyAmount(plan, tenant.getExtraUsers()),
        PlanCatalog.EXCESS_PER_OPERATOR,
        subscription.filter(BillingUseCaseImpl::isRecurringCard).isPresent(),
        options,
        tenant.getTrialEndsAt(),
        subscription
            .map(Subscription::getStatus)
            .filter(s -> s == SubscriptionStatus.ACTIVE || s == SubscriptionStatus.PAST_DUE)
            .isPresent(),
        checkoutUrl,
        cycle);
  }

  @Override
  public PlanOverview changeCycle(String tenantId, String cycle, Role role) {
    ensureBillingManager(role);
    Tenant tenant = findTenant(tenantId);
    BillingCycle target;
    try {
      target = BillingCycle.parse(cycle);
    } catch (IllegalArgumentException _) {
      throw new BusinessException("Escolha a cobrança mensal ou anual.");
    }
    if (PlanCatalog.isFree(tenant.getPlanId())) {
      throw new BusinessException("O plano cortesia não tem cobrança.");
    }
    if (target == tenant.getBillingCycle()) {
      return overview(tenant);
    }
    ensureOutsideAnnualLock(tenantId);
    if (recurringCardSubscription(tenantId).isPresent()) {
      return startCardPlanChange(tenant, tenant.getPlanId(), tenant.getExtraUsers(), target);
    }
    tenant.setBillingCycle(target);
    tenant.setUpdatedAt(LocalDateTime.now(ZoneId.systemDefault()));
    tenantRepository.save(tenant);
    if (log.isInfoEnabled()) {
      log.info(
          "Ciclo de cobrança alterado: tenantId={} ciclo={}",
          LogSanitizer.maskId(tenantId),
          target);
    }
    return overview(tenant);
  }

  private void ensureNoActiveCardSubscription(String tenantId) {
    if (recurringCardSubscription(tenantId)
        .filter(s -> s.getStatus() == SubscriptionStatus.ACTIVE)
        .isPresent()) {
      throw new BusinessException(
          "Sua assinatura no cartão já está ativa. Para mudar o plano ou o ciclo, use Plano e"
              + " usuários.");
    }
  }

  private void ensureOutsideAnnualLock(String tenantId) {
    Optional<Subscription> subscription = subscriptionRepository.findByTenantId(tenantId);
    Optional<LocalDate> availableFrom = annualLockUntil(subscription);
    if (availableFrom.isEmpty()) {
      return;
    }
    throw new BusinessException(
        "Seu plano anual está pago até "
            + subscription.map(Subscription::getCurrentPeriodEnd).map(BR_DATE::format).orElse("")
            + ". Mudanças de plano, de usuários adicionais ou de ciclo ficam liberadas a partir de "
            + BR_DATE.format(availableFrom.get())
            + ", 30 dias antes da renovação. Se precisar antes, fale com o suporte.");
  }

  private static Optional<LocalDate> annualLockUntil(Optional<Subscription> subscription) {
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    return subscription
        .filter(
            s ->
                s.getStatus() == SubscriptionStatus.ACTIVE
                    || s.getStatus() == SubscriptionStatus.PAST_DUE)
        .filter(s -> s.getCycle() == BillingCycle.YEARLY)
        .map(Subscription::getCurrentPeriodEnd)
        .map(end -> end.minusDays(ANNUAL_CHANGE_WINDOW_DAYS))
        .filter(today::isBefore);
  }

  private PlanOverview startCardPlanChange(
      Tenant tenant, String plan, int extraUsers, BillingCycle cycle) {
    if (!billingGateway.isConfigured()) {
      throw new BusinessException(
          "Não foi possível atualizar a assinatura agora. " + PAYMENT_SUPPORT_MESSAGE);
    }
    String planName =
        capitalize(plan) + (extraUsers > 0 ? " + " + extraUsers + " usuário(s) adicional(is)" : "");
    String baseUrl = stripTrailingSlash(frontendUrl);
    try {
      CheckoutSession checkout =
          billingGateway.createSubscriptionCheckout(
              tenant,
              planName,
              PlanCatalog.amount(plan, extraUsers, cycle),
              cycle,
              baseUrl + BILLING_SUCCESS_PATH,
              baseUrl + BILLING_PATH);
      checkoutSessionRepository.savePlanChange(
          checkout.id(), tenant.getId(), plan.toLowerCase(Locale.ROOT), extraUsers, cycle);
      if (log.isInfoEnabled()) {
        log.info(
            "Troca de plano aguardando pagamento: tenantId={} plano={} adicionais={} ciclo={}",
            LogSanitizer.maskId(tenant.getId()),
            LogSanitizer.neutralize(plan),
            extraUsers,
            cycle);
      }
      return overview(tenant, checkout.url());
    } catch (BillingGatewayException e) {
      log.error(
          "Falha ao criar checkout de troca de plano: tenantId={} error={}",
          LogSanitizer.maskId(tenant.getId()),
          e.getMessage());
      throw new BusinessException(
          "Não foi possível atualizar a assinatura agora. " + PAYMENT_SUPPORT_MESSAGE);
    }
  }

  private Optional<Subscription> applyPaidPlanChange(
      String checkoutSessionId,
      PlanChange change,
      String newAsaasSubscriptionId,
      String customerId) {
    Optional<Subscription> current = subscriptionRepository.findByTenantId(change.tenantId());
    String oldAsaasSubscriptionId = current.map(Subscription::getAsaasSubscriptionId).orElse(null);
    if (!hasText(newAsaasSubscriptionId) || newAsaasSubscriptionId.equals(oldAsaasSubscriptionId)) {
      return current;
    }
    Optional<Tenant> tenantOptional = tenantRepository.findById(change.tenantId());
    if (tenantOptional.isEmpty() || !checkoutSessionRepository.markPaid(checkoutSessionId)) {
      return current;
    }
    Tenant tenant = tenantOptional.get();
    BigDecimal unusedValue = unusedValue(current, tenant);
    tenant.setPlanId(change.planId());
    tenant.setExtraUsers(change.extraUsers());
    tenant.setBillingCycle(change.cycle());
    tenant.setUpdatedAt(LocalDateTime.now(ZoneId.systemDefault()));
    tenantRepository.save(tenant);
    LocalDate creditedEnd = moveDueDateForCredit(unusedValue, change, newAsaasSubscriptionId);
    Optional<Subscription> activated;
    try {
      activated =
          activateCardSubscription(
              newAsaasSubscriptionId, customerId, tenant.getId(), change.cycle(), creditedEnd);
    } catch (RuntimeException e) {
      undoCreditDueDate(creditedEnd, change, newAsaasSubscriptionId);
      throw e;
    }
    if (creditedEnd != null && log.isInfoEnabled()) {
      log.info(
          "Crédito do período anterior aplicado: tenantId={} valor={} novoFim={}",
          LogSanitizer.maskId(tenant.getId()),
          unusedValue,
          creditedEnd);
    }
    if (hasText(oldAsaasSubscriptionId)) {
      try {
        billingGateway.cancelSubscription(oldAsaasSubscriptionId);
      } catch (BillingGatewayException e) {
        log.error(
            "Plano trocado, mas a assinatura antiga não foi cancelada no Asaas: tenantId={} subscriptionId={} error={}",
            LogSanitizer.maskId(tenant.getId()),
            LogSanitizer.maskId(oldAsaasSubscriptionId),
            e.getMessage());
      }
    }
    if (log.isInfoEnabled()) {
      log.info(
          "Plano trocado após pagamento: tenantId={} plano={} adicionais={}",
          LogSanitizer.maskId(tenant.getId()),
          LogSanitizer.neutralize(change.planId()),
          change.extraUsers());
    }
    return activated;
  }

  private static BigDecimal unusedValue(Optional<Subscription> current, Tenant tenant) {
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    return current
        .filter(s -> s.getStatus() == SubscriptionStatus.ACTIVE)
        .filter(s -> s.getCurrentPeriodStart() != null && s.getCurrentPeriodEnd() != null)
        .filter(s -> s.getCurrentPeriodEnd().isAfter(today))
        .map(
            s -> {
              BillingCycle cycle = BillingCycle.orMonthly(s.getCycle());
              LocalDate start = s.getCurrentPeriodStart();
              long cycleDays = ChronoUnit.DAYS.between(start, cycle.periodEnd(start));
              if (!paidForCurrentPeriod(s, cycleDays)) {
                return BigDecimal.ZERO;
              }
              long unusedDays = ChronoUnit.DAYS.between(today, s.getCurrentPeriodEnd());
              String plan = hasText(s.getPlanTier()) ? s.getPlanTier() : tenant.getPlanId();
              return PlanCatalog.amount(plan, tenant.getExtraUsers(), cycle)
                  .multiply(BigDecimal.valueOf(unusedDays))
                  .divide(BigDecimal.valueOf(cycleDays), 2, RoundingMode.HALF_UP);
            })
        .orElse(BigDecimal.ZERO);
  }

  private static boolean paidForCurrentPeriod(Subscription subscription, long cycleDays) {
    LocalDate lastPayment = subscription.getLastPaymentDate();
    return lastPayment != null
        && !lastPayment.isBefore(
            subscription.getCurrentPeriodStart().minusDays(cycleDays + MAX_DUE_DATE_AHEAD_DAYS));
  }

  private LocalDate moveDueDateForCredit(
      BigDecimal unusedValue, PlanChange change, String asaasSubscriptionId) {
    if (unusedValue.signum() <= 0) {
      return null;
    }
    BillingCycle cycle = BillingCycle.orMonthly(change.cycle());
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    LocalDate periodEnd = cycle.periodEnd(today);
    BigDecimal newAmount = PlanCatalog.amount(change.planId(), change.extraUsers(), cycle);
    if (newAmount.signum() <= 0) {
      return null;
    }
    long creditDays =
        unusedValue
            .multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(today, periodEnd)))
            .divide(newAmount, 0, RoundingMode.FLOOR)
            .longValue();
    if (creditDays <= 0) {
      return null;
    }
    LocalDate creditedEnd = periodEnd.plusDays(creditDays);
    try {
      billingGateway.updateNextDueDate(asaasSubscriptionId, creditedEnd);
      return creditedEnd;
    } catch (BillingGatewayException e) {
      log.error(
          "Crédito do período anterior não aplicado; o Asaas recusou a nova data: tenantId={} subscriptionId={} error={}",
          LogSanitizer.maskId(change.tenantId()),
          LogSanitizer.maskId(asaasSubscriptionId),
          e.getMessage());
      return null;
    }
  }

  private void undoCreditDueDate(
      LocalDate creditedEnd, PlanChange change, String asaasSubscriptionId) {
    if (creditedEnd == null) {
      return;
    }
    LocalDate originalDue =
        BillingCycle.orMonthly(change.cycle()).nextDue(LocalDate.now(ZoneId.systemDefault()));
    try {
      billingGateway.updateNextDueDate(asaasSubscriptionId, originalDue);
    } catch (BillingGatewayException e) {
      log.error(
          "Troca não gravada e a data do crédito ficou no Asaas: tenantId={} subscriptionId={} data={} error={}",
          LogSanitizer.maskId(change.tenantId()),
          LogSanitizer.maskId(asaasSubscriptionId),
          creditedEnd,
          e.getMessage());
    }
  }

  private Optional<Subscription> recurringCardSubscription(String tenantId) {
    return subscriptionRepository
        .findByTenantId(tenantId)
        .filter(BillingUseCaseImpl::isRecurringCard);
  }

  private static boolean isRecurringCard(Subscription subscription) {
    return subscription.getAsaasSubscriptionId() != null
        && !subscription.getAsaasSubscriptionId().isBlank()
        && !BILLING_TYPE_PIX.equals(subscription.getBillingType())
        && subscription.getStatus() != SubscriptionStatus.CANCELLED;
  }

  private long operatorsInUse(String tenantId) {
    return userRepository.countByTenantIdAndRole(tenantId, Role.OPERATOR);
  }

  private static void ensureBillingManager(Role role) {
    if (role != Role.TENANT_ADMIN && role != Role.ADMIN) {
      throw new PermissionDeniedException("Só o administrador da loja altera o plano.");
    }
  }
}
