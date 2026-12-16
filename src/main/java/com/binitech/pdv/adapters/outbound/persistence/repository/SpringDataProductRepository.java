package com.binitech.pdv.adapters.outbound.persistence.repository;

import com.binitech.pdv.adapters.outbound.persistence.document.ProductDocument;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SpringDataProductRepository extends MongoRepository<ProductDocument, String> {

  Optional<ProductDocument> findByBarcode(String barcode);

  boolean existsByBarcode(String barcode);

  List<ProductDocument> findAllByUserId(String userId, Pageable pageable);

  Optional<ProductDocument> findByBarcodeAndUserId(String barcode, String userId);

  boolean existsByBarcodeAndUserId(String barcode, String userId);

  List<ProductDocument> findAllByTenantId(String tenantId, Pageable pageable);

  List<ProductDocument> findAllByTenantIdAndActiveTrueAndDeliveryVisibleTrue(String tenantId);

  Optional<ProductDocument> findByBarcodeAndTenantId(String barcode, String tenantId);

  List<ProductDocument> findAllByTenantIdAndBarcodeIn(String tenantId, Set<String> barcodes);

  boolean existsByBarcodeAndTenantId(String barcode, String tenantId);

  long countByTenantIdAndActiveTrue(String tenantId);

  List<ProductDocument> findAllByTenantIdAndActiveTrue(String tenantId);
}
