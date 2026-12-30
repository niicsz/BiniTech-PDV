package com.binitech.pdv.adapters.outbound.persistence.repository;

import com.binitech.pdv.adapters.outbound.persistence.document.SaleDocument;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface SpringDataSaleRepository extends MongoRepository<SaleDocument, String> {

  List<SaleDocument> findByTimestampBetween(LocalDateTime start, LocalDateTime end);

  List<SaleDocument> findAllByUserId(String userId, Pageable pageable);

  List<SaleDocument> findByTimestampBetweenAndUserId(
      LocalDateTime start, LocalDateTime end, String userId);

  @Query("{ 'payments.method': 'CREDIARIO', 'paid': false, 'status': { '$ne': 'RETURNED' } }")
  List<SaleDocument> findDebtors();

  @Query(
      "{ 'payments.method': 'CREDIARIO', 'paid': false, 'status': { '$ne': 'RETURNED' }, 'userId': ?0 }")
  List<SaleDocument> findDebtorsByUserId(String userId);

  List<SaleDocument> findAllByTenantId(String tenantId, Pageable pageable);

  @Query(
      value =
          "{ 'tenantId': ?0, 'userId': ?1, 'timestamp': { $gte: ?2 }, 'channel': { $ne: 'DELIVERY' } }",
      sort = "{ 'timestamp': -1 }")
  List<SaleDocument> findCounterSalesOfOperator(
      String tenantId, String userId, Instant since, Pageable pageable);

  Optional<SaleDocument> findByTenantIdAndClientSaleId(String tenantId, String clientSaleId);

  @Query("{ 'timestamp': { $gte: ?0, $lt: ?1 }, 'tenantId': ?2 }")
  List<SaleDocument> findByTimestampRangeAndTenantId(
      Instant startInclusive, Instant endExclusive, String tenantId);

  @Query(
      "{ 'payments.method': 'CREDIARIO', 'paid': false, 'status': { '$ne': 'RETURNED' }, 'tenantId': ?0 }")
  List<SaleDocument> findDebtorsByTenantId(String tenantId);

  long countByTenantIdAndTimestampBetween(String tenantId, LocalDateTime start, LocalDateTime end);
}
