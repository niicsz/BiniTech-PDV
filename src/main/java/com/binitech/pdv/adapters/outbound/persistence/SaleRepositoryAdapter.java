package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.SaleDocument;
import com.binitech.pdv.adapters.outbound.persistence.mapper.PersistenceMapper;
import com.binitech.pdv.adapters.outbound.persistence.repository.SpringDataSaleRepository;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.CreditPayment;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.SaleStatus;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
public class SaleRepositoryAdapter implements SaleRepositoryPort {

  private static final String FIELD_TIMESTAMP = "timestamp";
  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc(FIELD_TIMESTAMP), Sort.Order.desc("_id"));
  private static final String FIELD_RETURNS_VERSION = "returnsVersion";
  private static final String FIELD_TENANT_ID = "tenantId";
  private static final String FIELD_CUSTOMER_ID = "customerId";
  private static final String FIELD_PAYMENT_METHOD = "payments.method";
  private static final String FIELD_PAID = "paid";
  private static final String FIELD_CREDIT_PAYMENTS = "creditPayments";
  private static final String FIELD_CREDIT_VERSION = "creditVersion";
  private static final String FIELD_RETURNS_FISCAL_PENDING = "returns.fiscalPending";

  private final SpringDataSaleRepository repository;
  private final PersistenceMapper mapper;
  private final MongoTemplate mongo;

  public SaleRepositoryAdapter(
      SpringDataSaleRepository repository, PersistenceMapper mapper, MongoTemplate mongo) {
    this.repository = repository;
    this.mapper = mapper;
    this.mongo = mongo;
  }

  @Override
  public List<Sale> findFiscalPending(int limit) {
    Query query =
        Query.query(Criteria.where("fiscalPending").is(true))
            .with(Sort.by(Sort.Direction.ASC, FIELD_TIMESTAMP))
            .limit(limit);
    return mongo.find(query, SaleDocument.class).stream().map(mapper::toDomain).toList();
  }

  @Override
  public void markFiscalPublished(String id) {
    mongo.updateFirst(
        Query.query(Criteria.where("_id").is(id)),
        Update.update("fiscalPending", false),
        SaleDocument.class);
  }

  @Override
  public List<Sale> findReturnFiscalPending(int limit) {
    Query query =
        Query.query(Criteria.where(FIELD_RETURNS_FISCAL_PENDING).is(true))
            .with(Sort.by(Sort.Direction.ASC, FIELD_TIMESTAMP))
            .limit(limit);
    return mongo.find(query, SaleDocument.class).stream().map(mapper::toDomain).toList();
  }

  @Override
  public void markReturnFiscalPublished(String saleId, String returnId) {
    mongo.updateFirst(
        Query.query(Criteria.where("_id").is(saleId).and("returns._id").is(returnId)),
        Update.update("returns.$.fiscalPending", false),
        SaleDocument.class);
  }

  @Override
  public boolean markReviewed(String id, String tenantId, String reviewedBy, Instant reviewedAt) {
    Query query =
        Query.query(
            Criteria.where("_id")
                .is(id)
                .and(FIELD_TENANT_ID)
                .is(tenantId)
                .and("reviewReason")
                .ne(null)
                .and("reviewedAt")
                .is(null));
    Update update = Update.update("reviewedBy", reviewedBy).set("reviewedAt", reviewedAt);
    return mongo.updateFirst(query, update, SaleDocument.class).getModifiedCount() == 1;
  }

  @Override
  public List<Sale> findOpenCreditByCustomer(String tenantId, String customerId) {
    Query query =
        Query.query(
                openCredit()
                    .and(FIELD_TENANT_ID)
                    .is(tenantId)
                    .and(FIELD_CUSTOMER_ID)
                    .is(customerId))
            .with(Sort.by(Sort.Direction.ASC, FIELD_TIMESTAMP));
    return mongo.find(query, SaleDocument.class).stream()
        .map(mapper::toDomain)
        .filter(sale -> sale.getOpenCredit() > 0)
        .toList();
  }

  @Override
  public List<Sale> findCreditSalesWithoutCustomer(int limit) {
    Query query =
        Query.query(
                Criteria.where(FIELD_PAYMENT_METHOD)
                    .is(PaymentMethod.CREDIARIO.name())
                    .and(FIELD_CUSTOMER_ID)
                    .is(null)
                    .and("customerName")
                    .regex("\\S"))
            .with(Sort.by(Sort.Direction.DESC, FIELD_TIMESTAMP))
            .limit(limit);
    return mongo.find(query, SaleDocument.class).stream().map(mapper::toDomain).toList();
  }

  @Override
  public boolean linkCustomer(String id, String tenantId, String customerId) {
    Query query =
        Query.query(
            Criteria.where("_id")
                .is(id)
                .and(FIELD_TENANT_ID)
                .is(tenantId)
                .and(FIELD_CUSTOMER_ID)
                .is(null));
    return mongo
            .updateFirst(query, Update.update(FIELD_CUSTOMER_ID, customerId), SaleDocument.class)
            .getModifiedCount()
        == 1;
  }

  @Override
  public boolean addCreditPayment(Sale sale, CreditPayment payment) {
    Query query =
        Query.query(
            openCredit()
                .and("_id")
                .is(sale.getId())
                .and(FIELD_TENANT_ID)
                .is(sale.getTenantId())
                .andOperator(
                    returnsVersion(sale.getReturnsVersion()),
                    version(FIELD_CREDIT_VERSION, sale.getCreditVersion())));
    sale.addCreditPayment(payment);
    Update update =
        new Update()
            .push(FIELD_CREDIT_PAYMENTS, mapper.toDocument(payment))
            .inc(FIELD_CREDIT_VERSION, 1)
            .set(FIELD_PAID, sale.isPaid());
    return mongo.updateFirst(query, update, SaleDocument.class).getModifiedCount() == 1;
  }

  private static Criteria openCredit() {
    return Criteria.where(FIELD_PAYMENT_METHOD)
        .is(PaymentMethod.CREDIARIO.name())
        .and(FIELD_PAID)
        .is(false)
        .and("status")
        .ne(SaleStatus.RETURNED.name());
  }

  private static Criteria returnsVersion(int expected) {
    return version(FIELD_RETURNS_VERSION, expected);
  }

  private static Criteria version(String field, int expected) {
    return expected == 0 ? Criteria.where(field).in(null, 0) : Criteria.where(field).is(expected);
  }

  @Override
  public boolean appendReturn(Sale sale, int expectedReturnsVersion) {
    Criteria version = returnsVersion(expectedReturnsVersion);
    Query query = Query.query(Criteria.where("_id").is(sale.getId()).andOperator(version));
    Update update =
        new Update()
            .set("returns", sale.getReturns().stream().map(mapper::toDocument).toList())
            .set("returnedAmount", sale.getReturnedAmount())
            .set("returnedCost", sale.getReturnedCost())
            .set("status", sale.getStatus().name())
            .set(FIELD_RETURNS_VERSION, expectedReturnsVersion + 1);
    return mongo.updateFirst(query, update, SaleDocument.class).getModifiedCount() == 1;
  }

  @Override
  public List<Sale> findForCashSession(String tenantId, String cashSessionId) {
    Query query =
        Query.query(
            Criteria.where(FIELD_TENANT_ID)
                .is(tenantId)
                .orOperator(
                    Criteria.where("cashSessionId").is(cashSessionId),
                    Criteria.where("returns.cashSessionId").is(cashSessionId),
                    Criteria.where("creditPayment.cashSessionId").is(cashSessionId),
                    Criteria.where(FIELD_CREDIT_PAYMENTS + ".cashSessionId").is(cashSessionId)));
    return mongo.find(query, SaleDocument.class).stream().map(mapper::toDomain).toList();
  }

  @Override
  public Sale save(Sale sale) {
    var document = mapper.toDocument(sale);
    var saved = repository.save(document);
    return mapper.toDomain(saved);
  }

  @Override
  public Optional<Sale> findById(String id) {
    return repository.findById(id).map(mapper::toDomain);
  }

  @Override
  public Optional<Sale> findByClientSaleId(String tenantId, String clientSaleId) {
    return repository.findByTenantIdAndClientSaleId(tenantId, clientSaleId).map(mapper::toDomain);
  }

  @Override
  public List<Sale> findByTimestampBetween(LocalDateTime start, LocalDateTime end) {
    return repository.findByTimestampBetween(start, end).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<Sale> findAllByUserId(String userId, int page, int size) {
    return repository.findAllByUserId(userId, PageRequest.of(page, size, NEWEST_FIRST)).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<Sale> findByTimestampBetweenAndUserId(
      LocalDateTime start, LocalDateTime end, String userId) {
    return repository.findByTimestampBetweenAndUserId(start, end, userId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<Sale> findDebtors() {
    return repository.findDebtors().stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<Sale> findDebtorsByUserId(String userId) {
    return repository.findDebtorsByUserId(userId).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<Sale> findAllByTenantId(String tenantId, int page, int size) {
    return repository.findAllByTenantId(tenantId, PageRequest.of(page, size, NEWEST_FIRST)).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public Optional<Sale> findLastOfOperator(String tenantId, String userId, Instant since) {
    return repository
        .findCounterSalesOfOperator(tenantId, userId, since, PageRequest.of(0, 1))
        .stream()
        .findFirst()
        .map(mapper::toDomain);
  }

  @Override
  public List<Sale> findByTimestampRangeAndTenantId(
      Instant startInclusive, Instant endExclusive, String tenantId) {
    return repository
        .findByTimestampRangeAndTenantId(startInclusive, endExclusive, tenantId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<Sale> findDebtorsByTenantId(String tenantId) {
    return repository.findDebtorsByTenantId(tenantId).stream().map(mapper::toDomain).toList();
  }

  @Override
  public long countByTenantIdAndTimestampBetween(
      String tenantId, LocalDateTime start, LocalDateTime end) {
    return repository.countByTenantIdAndTimestampBetween(tenantId, start, end);
  }
}
