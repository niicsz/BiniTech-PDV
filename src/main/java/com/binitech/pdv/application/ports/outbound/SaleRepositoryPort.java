package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.CreditPayment;
import com.binitech.pdv.domain.Sale;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SaleRepositoryPort {

  Sale save(Sale sale);

  boolean markReviewed(String id, String tenantId, String reviewedBy, Instant reviewedAt);

  boolean appendReturn(Sale sale, int expectedReturnsVersion);

  List<Sale> findFiscalPending(int limit);

  void markFiscalPublished(String id);

  List<Sale> findReturnFiscalPending(int limit);

  void markReturnFiscalPublished(String saleId, String returnId);

  Optional<Sale> findById(String id);

  Optional<Sale> findLastOfOperator(String tenantId, String userId, Instant since);

  Optional<Sale> findByClientSaleId(String tenantId, String clientSaleId);

  List<Sale> findByTimestampBetween(LocalDateTime start, LocalDateTime end);

  List<Sale> findAllByUserId(String userId, int page, int size);

  List<Sale> findByTimestampBetweenAndUserId(LocalDateTime start, LocalDateTime end, String userId);

  List<Sale> findDebtors();

  List<Sale> findDebtorsByUserId(String userId);

  List<Sale> findAllByTenantId(String tenantId, int page, int size);

  List<Sale> findByTimestampRangeAndTenantId(
      Instant startInclusive, Instant endExclusive, String tenantId);

  List<Sale> findDebtorsByTenantId(String tenantId);

  List<Sale> findForCashSession(String tenantId, String cashSessionId);

  long countByTenantIdAndTimestampBetween(String tenantId, LocalDateTime start, LocalDateTime end);

  List<Sale> findOpenCreditByCustomer(String tenantId, String customerId);

  List<Sale> findCreditSalesWithoutCustomer(int limit);

  boolean linkCustomer(String id, String tenantId, String customerId);

  boolean addCreditPayment(Sale sale, CreditPayment payment);
}
