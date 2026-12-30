package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.SaleUseCasePort;
import com.binitech.pdv.application.ports.outbound.CashSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PreSaleRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PromotionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.CashSession;
import com.binitech.pdv.domain.CreditPayment;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.PreSale;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.ProductSalesReport;
import com.binitech.pdv.domain.ProductSalesSummary;
import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.domain.PromotionPricing;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.ReportPeriod;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.SaleReturn;
import com.binitech.pdv.domain.SaleReturnRequest;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.PreSaleStatus;
import com.binitech.pdv.utils.enums.RefundMethod;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.SaleStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SaleUseCaseImpl implements SaleUseCasePort {

  static final String CANCELLATION_REASON = "Venda cancelada no caixa";
  private static final Duration LAST_SALE_WINDOW = Duration.ofHours(24);

  private static final Logger log = LoggerFactory.getLogger(SaleUseCaseImpl.class);
  private static final int DEFAULT_PAGE = 0;
  private static final int DEFAULT_PAGE_SIZE = 100;
  private static final int MAX_PAGE_SIZE = 200;
  private static final int OFFLINE_MAX_AGE_DAYS = 30;

  private final SaleRepositoryPort saleRepository;
  private final ProductRepositoryPort productRepository;
  private final ZoneId businessZone;
  private final SaleFiscalPublisher fiscalPublisher;
  private final CashSessionRepositoryPort cashSessions;
  private final PreSaleRepositoryPort preSales;
  private final PromotionRepositoryPort promotions;
  private final SaleApprovalGuard approvals;
  private final CustomerDirectory customers;
  private final StoreCreditLedger storeCredit;

  public record Extras(
      PreSaleRepositoryPort preSales,
      PromotionRepositoryPort promotions,
      SaleApprovalGuard approvals,
      CustomerDirectory customers,
      StoreCreditLedger storeCredit) {

    public Extras(
        PreSaleRepositoryPort preSales,
        PromotionRepositoryPort promotions,
        SaleApprovalGuard approvals) {
      this(preSales, promotions, approvals, null, null);
    }
  }

  private record Authorization(Consumer<Sale> grant, Consumer<Sale> revoke) {
    private static final Authorization TRUSTED = new Authorization(sale -> {}, sale -> {});
  }

  public SaleUseCaseImpl(
      SaleRepositoryPort saleRepository,
      ProductRepositoryPort productRepository,
      ZoneId businessZone) {
    this(saleRepository, productRepository, businessZone, null);
  }

  public SaleUseCaseImpl(
      SaleRepositoryPort saleRepository,
      ProductRepositoryPort productRepository,
      ZoneId businessZone,
      SaleFiscalPublisher fiscalPublisher) {
    this(saleRepository, productRepository, businessZone, fiscalPublisher, null);
  }

  public SaleUseCaseImpl(
      SaleRepositoryPort saleRepository,
      ProductRepositoryPort productRepository,
      ZoneId businessZone,
      SaleFiscalPublisher fiscalPublisher,
      CashSessionRepositoryPort cashSessions) {
    this(
        saleRepository,
        productRepository,
        businessZone,
        fiscalPublisher,
        cashSessions,
        new Extras(null, null, null));
  }

  public SaleUseCaseImpl(
      SaleRepositoryPort saleRepository,
      ProductRepositoryPort productRepository,
      ZoneId businessZone,
      SaleFiscalPublisher fiscalPublisher,
      CashSessionRepositoryPort cashSessions,
      PreSaleRepositoryPort preSales) {
    this(
        saleRepository,
        productRepository,
        businessZone,
        fiscalPublisher,
        cashSessions,
        new Extras(preSales, null, null));
  }

  public SaleUseCaseImpl(
      SaleRepositoryPort saleRepository,
      ProductRepositoryPort productRepository,
      ZoneId businessZone,
      SaleFiscalPublisher fiscalPublisher,
      CashSessionRepositoryPort cashSessions,
      Extras extras) {
    this.saleRepository = saleRepository;
    this.productRepository = productRepository;
    this.businessZone = businessZone;
    this.fiscalPublisher = fiscalPublisher;
    this.cashSessions = cashSessions;
    this.preSales = extras.preSales();
    this.promotions = extras.promotions();
    this.approvals = extras.approvals();
    this.customers = extras.customers();
    this.storeCredit = extras.storeCredit();
  }

  @Override
  public Sale createSale(Sale sale, String userId, String tenantId) {
    return register(sale, userId, tenantId, Authorization.TRUSTED);
  }

  @Override
  public Sale createSale(Sale sale, String userId, String tenantId, Role role) {
    return register(sale, userId, tenantId, operatorAuthorization(userId, tenantId, role));
  }

  private Authorization operatorAuthorization(String userId, String tenantId, Role role) {
    if (approvals == null) {
      return Authorization.TRUSTED;
    }
    return new Authorization(
        sale -> {
          if (sale.isOffline()) {
            approvals.reviewOffline(
                sale, () -> expectedTotal(sale, tenantId), userId, tenantId, role);
          } else {
            approvals.authorize(sale, userId, tenantId, role);
          }
        },
        sale -> approvals.release(sale, tenantId));
  }

  private double expectedTotal(Sale sale, String tenantId) {
    PromotionPricing pricing =
        promotions == null
            ? PromotionPricing.NONE
            : PromotionPricing.at(
                promotions.findByTenantId(tenantId),
                sale.getTimestamp().atZone(ZoneId.systemDefault()).toInstant(),
                businessZone);
    return Money.sum(
        sale.getItems().stream()
            .map(
                item -> {
                  double regular = Money.multiply(item.getRegularPrice(), item.getQuantity());
                  double saving =
                      pricing
                          .best(
                              item.getProductId(),
                              item.getRegularPrice(),
                              item.getQuantity(),
                              item.getUnit())
                          .map(PromotionPricing.Applied::saving)
                          .orElse(0.0);
                  return Money.round(regular - saving);
                }));
  }

  private Sale register(Sale sale, String userId, String tenantId, Authorization authorization) {
    if (log.isDebugEnabled()) {
      log.debug(
          "Criando venda com {} item(ns) para tenantId={}",
          sale.getItems().size(),
          LogSanitizer.maskId(tenantId));
    }

    Optional<Sale> alreadySaved = findByClientSaleId(sale, tenantId);
    if (alreadySaved.isPresent()) {
      return alreadySaved.get();
    }
    prepareOffline(sale);

    Map<String, Product> productsById = loadProductsForSale(sale.getItems());
    validateAndEnrichItems(sale, productsById, tenantId, pricingFor(sale, tenantId));

    sale.recalculate();
    sale.validate();

    sale.setUserId(userId);
    sale.setTenantId(tenantId);
    sale.setTimestamp(saleTimestamp(sale));
    sale.setCustomerCpf(documentOrNull(sale.getCustomerCpf()));
    sale.setFiscalPending(fiscalPublisher != null && !sale.isOffline());
    sale.setCashSessionId(openCashSessionId(tenantId, userId));
    identifyCustomer(sale, tenantId);

    authorization.grant().accept(sale);
    if (customers != null) {
      customers.registerCreditCustomer(sale, tenantId);
    }
    Sale saved;
    StoreCreditLedger.Movement creditUse = null;
    try {
      creditUse = chargeStoreCredit(sale, userId, tenantId);
      saved = persist(sale, productsById, tenantId);
    } catch (RuntimeException e) {
      undoStoreCredit(creditUse);
      authorization.revoke().accept(sale);
      return findByClientSaleId(sale, tenantId).orElseThrow(() -> e);
    }
    if (approvals != null) {
      approvals.attach(saved, tenantId);
    }
    if (creditUse != null) {
      storeCredit.attachSale(creditUse, saved.getId());
    }
    publishToFiscal(saved, productsById);
    if (log.isDebugEnabled()) {
      log.debug(
          "Venda criada com sucesso: id={} total={}",
          LogSanitizer.maskId(saved.getId()),
          saved.getTotalAmount());
    }
    return saved;
  }

  private StoreCreditLedger.Movement chargeStoreCredit(Sale sale, String userId, String tenantId) {
    if (sale.storeCreditUsed() <= 0) {
      return null;
    }
    return ledger().charge(sale, userId, tenantId);
  }

  private void undoStoreCredit(StoreCreditLedger.Movement movement) {
    if (movement != null) {
      storeCredit.undo(movement);
    }
  }

  private StoreCreditLedger ledger() {
    if (storeCredit == null) {
      throw new BusinessException("Crédito na loja indisponível.");
    }
    return storeCredit;
  }

  private void identifyCustomer(Sale sale, String tenantId) {
    if (customers != null) {
      customers.identify(sale, tenantId);
    }
  }

  private Sale persist(Sale sale, Map<String, Product> productsById, String tenantId) {
    String preSaleId = claimPreSale(sale, tenantId);
    Map<String, BigDecimal> reserved;
    try {
      reserved = reserveStock(sale, productsById, tenantId);
    } catch (RuntimeException e) {
      releasePreSale(preSaleId, tenantId);
      throw e;
    }
    Sale saved;
    try {
      saved = saleRepository.save(sale);
    } catch (RuntimeException e) {
      releaseStock(reserved, tenantId);
      releasePreSale(preSaleId, tenantId);
      throw e;
    }
    if (preSaleId != null) {
      preSales.attachSale(preSaleId, tenantId, saved.getId());
    }
    return saved;
  }

  @Override
  public void releaseApproval(Sale sale, String tenantId) {
    if (approvals != null) {
      approvals.release(sale, tenantId);
    }
  }

  @Override
  public Sale reviewSale(String id, String tenantId, String reviewer, Role role) {
    if (!isPrivileged(role)) {
      throw new PermissionDeniedException("Só o administrador da loja confere vendas.");
    }
    findOwnedSale(id, tenantId);
    if (!saleRepository.markReviewed(id, tenantId, reviewer, Instant.now())) {
      throw new BusinessException("Esta venda não está esperando conferência.");
    }
    return findOwnedSale(id, tenantId);
  }

  @Override
  public Sale authorizeSale(Sale sale, String userId, String tenantId, Role role) {
    Map<String, Product> productsById = loadProductsForSale(sale.getItems());
    validateAndEnrichItems(sale, productsById, tenantId, pricingFor(sale, tenantId));
    sale.recalculate();
    sale.validate();
    if (hasPreSale(sale)) {
      openPreSale(sale.getPreSaleId(), tenantId);
    }
    identifyCustomer(sale, tenantId);
    if (sale.storeCreditUsed() > 0) {
      ledger().requireBalance(sale, tenantId);
    }
    if (approvals != null) {
      approvals.authorize(sale, userId, tenantId, role);
    }
    return sale;
  }

  private Optional<Sale> findByClientSaleId(Sale sale, String tenantId) {
    String clientSaleId = sale.getClientSaleId();
    if (clientSaleId == null || clientSaleId.isBlank()) {
      sale.setClientSaleId(null);
      return Optional.empty();
    }
    return saleRepository.findByClientSaleId(tenantId, clientSaleId);
  }

  private void prepareOffline(Sale sale) {
    if (!sale.isOffline()) {
      return;
    }
    if (sale.getClientSaleId() == null) {
      throw new BusinessException("A venda feita sem internet precisa do código gerado no caixa.");
    }
    if (hasPreSale(sale)) {
      throw new BusinessException("Comanda não pode ser fechada numa venda feita sem internet.");
    }
    if (sale.storeCreditUsed() > 0) {
      throw new BusinessException("O crédito na loja só pode ser usado com internet.");
    }
    LocalDateTime oldest =
        LocalDateTime.now(ZoneId.systemDefault()).minusDays(OFFLINE_MAX_AGE_DAYS);
    if (sale.getTimestamp() == null || sale.getTimestamp().isBefore(oldest)) {
      throw new BusinessException(
          "A venda feita sem internet tem mais de "
              + OFFLINE_MAX_AGE_DAYS
              + " dias e não pode mais ser enviada.");
    }
    sale.setSkipStockValidation(true);
    sale.setAgreedPrices(true);
  }

  private static LocalDateTime saleTimestamp(Sale sale) {
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
    if (!sale.isOffline() || sale.getTimestamp().isAfter(now)) {
      return now;
    }
    return sale.getTimestamp();
  }

  private static boolean hasPreSale(Sale sale) {
    return sale.getPreSaleId() != null && !sale.getPreSaleId().isBlank();
  }

  private PreSale openPreSale(String preSaleId, String tenantId) {
    if (preSales == null) {
      throw new BusinessException("Comandas indisponíveis.");
    }
    PreSale preSale =
        preSales
            .findByIdAndTenantId(preSaleId, tenantId)
            .orElseThrow(() -> new BusinessException("Comanda não encontrada."));
    preSale.ensureOpen();
    return preSale;
  }

  private String claimPreSale(Sale sale, String tenantId) {
    if (!hasPreSale(sale)) {
      sale.setPreSaleId(null);
      return null;
    }
    String preSaleId = sale.getPreSaleId();
    try {
      PreSale preSale = openPreSale(preSaleId, tenantId);
      if (!preSales.close(preSaleId, tenantId, PreSaleStatus.PAID, Instant.now())) {
        throw new BusinessException(
            "A comanda #" + preSale.getNumber() + " acabou de mudar. Busque de novo.");
      }
      return preSaleId;
    } catch (BusinessException e) {
      if (!sale.isPaymentConfirmed()) {
        throw e;
      }
      if (log.isWarnEnabled()) {
        log.warn(
            "Pagamento já recebido, venda registrada sem baixar a comanda: comanda={} motivo={}",
            LogSanitizer.maskId(preSaleId),
            e.getMessage());
      }
      sale.setPreSaleId(null);
      return null;
    }
  }

  private void releasePreSale(String preSaleId, String tenantId) {
    if (preSaleId != null) {
      preSales.reopen(preSaleId, tenantId);
    }
  }

  private void publishToFiscal(Sale saved, Map<String, Product> productsById) {
    if (fiscalPublisher == null || saved.isOffline()) {
      return;
    }
    try {
      fiscalPublisher.publish(saved, productsById);
    } catch (RuntimeException e) {
      if (log.isWarnEnabled()) {
        log.warn(
            "Venda salva, envio ao serviço fiscal fica para o reenvio: id={} erro={}",
            LogSanitizer.maskId(saved.getId()),
            e.getMessage());
      }
    }
  }

  private String openCashSessionId(String tenantId, String userId) {
    if (cashSessions == null) {
      return null;
    }
    return cashSessions.findOpen(tenantId, userId).map(CashSession::getId).orElse(null);
  }

  private static String documentOrNull(String value) {
    if (value == null) {
      return null;
    }
    String document = value.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "");
    return document.isEmpty() ? null : document;
  }

  private Map<String, Product> loadProductsForSale(List<SaleItem> items) {
    Map<String, Product> productsById = new HashMap<>();
    for (SaleItem item : items) {
      if (productsById.containsKey(item.getProductId())) {
        continue;
      }
      Product product =
          productRepository
              .findById(item.getProductId())
              .orElseThrow(
                  () -> {
                    if (log.isErrorEnabled()) {
                      log.error(
                          "Produto não encontrado ao criar venda: productId={}",
                          LogSanitizer.maskId(item.getProductId()));
                    }
                    return new ResourceNotFoundException("Produto", "id", item.getProductId());
                  });
      productsById.put(product.getId(), product);
    }
    return productsById;
  }

  private PromotionPricing pricingFor(Sale sale, String tenantId) {
    if (promotions == null) {
      return PromotionPricing.NONE;
    }
    Instant at = sale.getPricedAt() == null ? Instant.now() : sale.getPricedAt();
    return PromotionPricing.at(promotions.findByTenantId(tenantId), at, businessZone);
  }

  private void validateAndEnrichItems(
      Sale sale, Map<String, Product> productsById, String tenantId, PromotionPricing pricing) {
    for (SaleItem item : sale.getItems()) {
      Product product = productsById.get(item.getProductId());
      validateProductTenant(product, tenantId);
      if (!sale.isOffline()) {
        validateProductActive(product);
      }
      item.setUnit(product.getUnit());
      item.setQuantity(
          Quantity.require(item.getQuantity(), product.getUnit(), product.getDescription()));
      validateStock(sale, item, product);
      enrichItem(item, product, keepsChargedPrice(sale, item), pricing);
    }
  }

  private void validateProductTenant(Product product, String tenantId) {
    if (!Objects.equals(product.getTenantId(), tenantId)) {
      if (log.isWarnEnabled()) {
        log.warn(
            "Produto não pertence ao tenant: productId={}", LogSanitizer.maskId(product.getId()));
      }
      throw new BusinessException(
          "Produto não pertence ao seu catálogo: " + product.getDescription());
    }
  }

  private void validateProductActive(Product product) {
    if (!product.isActive()) {
      if (log.isWarnEnabled()) {
        log.warn(
            "Tentativa de venda de produto inativo: productId={}",
            LogSanitizer.maskId(product.getId()));
      }
      throw new BusinessException("Produto inativo: " + product.getDescription());
    }
  }

  private void validateStock(Sale sale, SaleItem item, Product product) {
    if (!sale.isSkipStockValidation()
        && product.getStockQuantity().compareTo(item.getQuantity()) < 0) {
      if (log.isWarnEnabled()) {
        log.warn(
            "Estoque insuficiente: productId={} disponível={} solicitado={}",
            LogSanitizer.maskId(product.getId()),
            product.getStockQuantity(),
            item.getQuantity());
      }
      throw new BusinessException(
          String.format(
              "Estoque insuficiente para '%s'. Disponível: %s, Solicitado: %s",
              product.getDescription(),
              Quantity.format(product.getStockQuantity()),
              Quantity.format(item.getQuantity())));
    }
  }

  private static boolean keepsChargedPrice(Sale sale, SaleItem item) {
    return sale.isAgreedPrices() && (!sale.isOffline() || item.getUnitPrice() > 0);
  }

  private void enrichItem(
      SaleItem item, Product product, boolean agreedPrice, PromotionPricing pricing) {
    item.setProductDescription(product.getDescription());
    item.setCostPrice(product.getCostPrice());
    double regularPrice = product.getPrice();
    if (agreedPrice) {
      keepAgreedPromotion(item, regularPrice, pricing);
      return;
    }
    pricing
        .best(product.getId(), regularPrice, item.getQuantity(), product.getUnit())
        .ifPresentOrElse(
            applied ->
                item.applyPromotion(
                    regularPrice,
                    applied.unitPrice(),
                    applied.promotionDiscount(),
                    applied.promotionId(),
                    applied.promotionName()),
            () -> item.applyPromotion(regularPrice, regularPrice, 0, null, null));
  }

  private static void keepAgreedPromotion(
      SaleItem item, double regularPrice, PromotionPricing pricing) {
    double gross = Money.multiply(item.getUnitPrice(), item.getQuantity());
    double promotionDiscount = Money.round(item.getPromotionDiscount());
    if (promotionDiscount < 0
        || (promotionDiscount > 0 && Money.compare(promotionDiscount, gross) >= 0)) {
      throw new BusinessException(
          "Desconto de promoção inválido para " + item.getProductDescription() + ".");
    }
    String promotionId = item.getPromotionId();
    String promotionName =
        promotionId == null
            ? null
            : pricing.find(promotionId).map(Promotion::getName).orElse(item.getPromotionName());
    item.applyPromotion(
        regularPrice, item.getUnitPrice(), promotionDiscount, promotionId, promotionName);
  }

  @Override
  public Sale findById(String id, String tenantId) {
    log.debug("Buscando venda por id={} tenantId={}", id, LogSanitizer.maskId(tenantId));
    return findOwnedSale(id, tenantId);
  }

  @Override
  public List<Sale> listSalesByDay(LocalDate date, String tenantId) {
    log.debug("Listando vendas por dia: date={} tenantId={}", date, LogSanitizer.maskId(tenantId));
    Instant startInclusive = date.atStartOfDay(businessZone).toInstant();
    Instant endExclusive = date.plusDays(1).atStartOfDay(businessZone).toInstant();
    return saleRepository.findByTimestampRangeAndTenantId(startInclusive, endExclusive, tenantId);
  }

  @Override
  public List<Sale> listSalesByPeriod(LocalDate startDate, LocalDate endDate, String tenantId) {
    log.debug(
        "Listando vendas por período: {} a {} tenantId={}",
        startDate,
        endDate,
        LogSanitizer.maskId(tenantId));
    if (endDate.isBefore(startDate)) {
      throw new BusinessException("A data final não pode ser anterior à data inicial.");
    }
    Instant startInclusive = startDate.atStartOfDay(businessZone).toInstant();
    Instant endExclusive = endDate.plusDays(1).atStartOfDay(businessZone).toInstant();
    return saleRepository.findByTimestampRangeAndTenantId(startInclusive, endExclusive, tenantId);
  }

  @Override
  public List<ProductSalesSummary> summarizeProductSales(
      LocalDate startDate, LocalDate endDate, String tenantId) {
    ReportPeriod period = ReportPeriod.of(startDate, endDate);
    return ProductSalesReport.summarize(listSalesByPeriod(period.start(), period.end(), tenantId));
  }

  @Override
  public List<Sale> listAll(String tenantId) {
    if (log.isDebugEnabled()) {
      log.debug("Listando todas as vendas: tenantId={}", LogSanitizer.maskId(tenantId));
    }
    return listAll(tenantId, DEFAULT_PAGE, DEFAULT_PAGE_SIZE);
  }

  @Override
  public List<Sale> listAll(String tenantId, int page, int size) {
    int sanitizedPage = sanitizePage(page);
    int sanitizedSize = sanitizeSize(size);
    if (log.isDebugEnabled()) {
      log.debug(
          "Listando vendas paginadas: tenantId={} page={} size={}",
          LogSanitizer.maskId(tenantId),
          sanitizedPage,
          sanitizedSize);
    }
    return saleRepository.findAllByTenantId(tenantId, sanitizedPage, sanitizedSize);
  }

  private Map<String, BigDecimal> reserveStock(
      Sale sale, Map<String, Product> productsById, String tenantId) {
    Map<String, BigDecimal> requested = new LinkedHashMap<>();
    for (SaleItem item : sale.getItems()) {
      requested.merge(item.getProductId(), item.getQuantity(), BigDecimal::add);
    }
    Map<String, BigDecimal> reserved = new LinkedHashMap<>();
    for (Map.Entry<String, BigDecimal> entry : requested.entrySet()) {
      String productId = entry.getKey();
      BigDecimal quantity = entry.getValue();
      if (sale.isSkipStockValidation()) {
        BigDecimal decreased = productRepository.decreaseStockUpTo(productId, tenantId, quantity);
        if (decreased.signum() > 0) {
          reserved.put(productId, decreased);
        }
        continue;
      }
      if (!productRepository.decreaseStock(productId, tenantId, quantity)) {
        releaseStock(reserved, tenantId);
        if (log.isWarnEnabled()) {
          log.warn(
              "Estoque esgotado durante a venda: productId={} solicitado={}",
              LogSanitizer.maskId(productId),
              quantity);
        }
        throw new BusinessException(
            String.format(
                "Estoque insuficiente para '%s': outra venda acabou de usar o estoque.",
                productsById.get(productId).getDescription()));
      }
      reserved.put(productId, quantity);
    }
    return reserved;
  }

  private void releaseStock(Map<String, BigDecimal> reserved, String tenantId) {
    reserved.forEach(
        (productId, quantity) -> productRepository.increaseStock(productId, tenantId, quantity));
  }

  private int sanitizePage(Integer page) {
    return page == null || page < 0 ? DEFAULT_PAGE : page;
  }

  private int sanitizeSize(Integer size) {
    if (size == null || size <= 0) {
      return DEFAULT_PAGE_SIZE;
    }
    return Math.min(size, MAX_PAGE_SIZE);
  }

  @Override
  public List<Sale> listDebtors(String tenantId) {
    log.debug("Listando devedores: tenantId={}", LogSanitizer.maskId(tenantId));
    return saleRepository.findDebtorsByTenantId(tenantId);
  }

  @Override
  public Sale markAsPaid(String id, String userId, String tenantId, Role role) {
    if (log.isInfoEnabled()) {
      log.info(
          "Marcando venda como paga: id={} tenantId={} role={}",
          LogSanitizer.maskId(id),
          LogSanitizer.maskId(tenantId),
          role);
    }
    Sale sale = findOwnedSale(id, tenantId);

    if (!isPrivileged(role) && !Objects.equals(sale.getUserId(), userId)) {
      log.warn("Sem permissão para marcar venda como paga: id={}", LogSanitizer.maskId(id));
      throw new ResourceNotFoundException("Venda", "id", id);
    }

    if (sale.getStatus() == SaleStatus.RETURNED) {
      throw new BusinessException("Esta venda foi devolvida por completo e não tem débito.");
    }

    if (sale.getOpenCredit() > 0) {
      sale.addCreditPayment(
          new CreditPayment(
              sale.getOpenCredit(),
              null,
              LocalDateTime.now(ZoneId.systemDefault()),
              userId,
              null,
              null,
              null));
    }
    sale.setPaid(true);
    Sale saved = saleRepository.save(sale);
    if (log.isInfoEnabled()) {
      log.info("Venda marcada como paga com sucesso: id={}", LogSanitizer.maskId(saved.getId()));
    }
    return saved;
  }

  @Override
  public Sale registerReturn(
      String id, SaleReturnRequest request, String userId, String tenantId, Role role) {
    if (!isPrivileged(role)) {
      log.warn("Devolução negada para papel sem permissão: role={}", role);
      throw new PermissionDeniedException("Só o administrador da loja pode registrar devoluções.");
    }
    return saveReturn(findOwnedSale(id, tenantId), request, userId, tenantId);
  }

  @Override
  public Optional<Sale> findLastSale(String userId, String tenantId) {
    return saleRepository.findLastOfOperator(
        tenantId, userId, Instant.now().minus(LAST_SALE_WINDOW));
  }

  @Override
  public Sale cancelLastSale(
      String id, SaleCancellation cancellation, String userId, String tenantId, Role role) {
    Sale sale = findOwnedSale(id, tenantId);
    boolean last =
        findLastSale(userId, tenantId).filter(found -> found.getId().equals(id)).isPresent();
    if (!last) {
      throw new BusinessException(
          "Só dá para cancelar aqui a sua última venda. Para outra, registre a devolução em Vendas.");
    }
    if (sale.getStatus() == SaleStatus.RETURNED) {
      throw new BusinessException("Esta venda já foi cancelada ou devolvida.");
    }
    if (sale.getStatus() == SaleStatus.PARTIALLY_RETURNED) {
      throw new BusinessException(
          "Esta venda já teve devolução. Devolva o restante dos itens em Vendas.");
    }
    SaleReturnRequest everything =
        new SaleReturnRequest(
            sale.getItems().stream()
                .collect(
                    Collectors.toMap(
                        SaleItem::getProductId, SaleItem::getQuantity, BigDecimal::add)),
            cancellation.refundMethod(),
            CANCELLATION_REASON,
            true,
            cancellation.customerId());
    if (isPrivileged(role)) {
      return saveReturn(sale, everything, userId, tenantId);
    }
    if (approvals == null) {
      throw new PermissionDeniedException("Só o administrador da loja pode cancelar vendas.");
    }
    String approvalId = cancellation.approvalId();
    approvals.authorizeCancellation(sale, approvalId, userId, tenantId);
    Sale cancelled;
    try {
      cancelled = saveReturn(sale, everything, userId, tenantId);
    } catch (BusinessException e) {
      approvals.releaseCancellation(approvalId, tenantId);
      throw e;
    }
    approvals.attachCancellation(approvalId, tenantId, id);
    return cancelled;
  }

  private Sale saveReturn(Sale sale, SaleReturnRequest request, String userId, String tenantId) {
    String id = sale.getId();
    int expectedVersion = sale.getReturnsVersion();
    SaleReturn saleReturn =
        sale.registerReturn(
            request,
            UUID.randomUUID().toString(),
            userId,
            LocalDateTime.now(ZoneId.systemDefault()));
    saleReturn.setFiscalPending(fiscalPublisher != null);
    if (saleReturn.getRefundMethod() == RefundMethod.CASH) {
      saleReturn.setCashSessionId(openCashSessionId(tenantId, userId));
    }

    StoreCreditLedger.Movement creditBack = null;
    if (saleReturn.getStoreCredit() > 0) {
      creditBack = ledger().giveBack(sale, saleReturn);
    }
    if (!appendReturn(sale, expectedVersion, creditBack)) {
      if (log.isWarnEnabled()) {
        log.warn("Devolução concorrente na mesma venda: id={}", LogSanitizer.maskId(id));
      }
      throw new BusinessException(
          "Esta venda acabou de receber outra devolução. Abra a venda de novo e confira.");
    }
    sale.setReturnsVersion(expectedVersion + 1);

    if (saleReturn.isRestocked()) {
      restock(saleReturn, tenantId);
    }
    publishReturnToFiscal(sale, saleReturn);
    if (log.isInfoEnabled()) {
      log.info(
          "Devolução registrada: venda={} valor={} forma={} estoque={}",
          LogSanitizer.maskId(id),
          saleReturn.getRefundAmount(),
          saleReturn.getRefundMethod(),
          saleReturn.isRestocked());
    }
    return sale;
  }

  private boolean appendReturn(
      Sale sale, int expectedVersion, StoreCreditLedger.Movement creditBack) {
    boolean appended = false;
    try {
      appended = saleRepository.appendReturn(sale, expectedVersion);
    } finally {
      if (!appended) {
        undoStoreCredit(creditBack);
      }
    }
    return appended;
  }

  private void publishReturnToFiscal(Sale sale, SaleReturn saleReturn) {
    if (fiscalPublisher == null) {
      return;
    }
    try {
      fiscalPublisher.publishReturn(sale, saleReturn);
    } catch (RuntimeException e) {
      if (log.isWarnEnabled()) {
        log.warn(
            "Devolução salva, envio ao serviço fiscal fica para o reenvio: venda={} erro={}",
            LogSanitizer.maskId(sale.getId()),
            e.getMessage());
      }
    }
  }

  private void restock(SaleReturn saleReturn, String tenantId) {
    for (SaleItem item : saleReturn.getItems()) {
      boolean restocked =
          productRepository.increaseStock(item.getProductId(), tenantId, item.getQuantity());
      if (!restocked && log.isWarnEnabled()) {
        log.warn(
            "Produto da devolução não existe mais, estoque não reposto: productId={}",
            LogSanitizer.maskId(item.getProductId()));
      }
    }
  }

  private Sale findOwnedSale(String id, String tenantId) {
    Sale sale =
        saleRepository
            .findById(id)
            .orElseThrow(
                () -> {
                  log.warn("Venda não encontrada: id={}", LogSanitizer.maskId(id));
                  return new ResourceNotFoundException("Venda", "id", id);
                });
    if (!Objects.equals(sale.getTenantId(), tenantId)) {
      log.warn(
          "Acesso negado à venda de outro tenant: id={} tenantId={}",
          LogSanitizer.maskId(id),
          LogSanitizer.maskId(tenantId));
      throw new ResourceNotFoundException("Venda", "id", id);
    }
    return sale;
  }

  private boolean isPrivileged(Role role) {
    return role == Role.ADMIN || role == Role.TENANT_ADMIN || role == Role.SUPER_ADMIN;
  }
}
