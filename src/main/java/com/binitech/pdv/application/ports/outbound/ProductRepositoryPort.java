package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.Product;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ProductRepositoryPort {

  Product save(Product product);

  List<Product> saveAll(List<Product> products);

  Optional<Product> findById(String id);

  Optional<Product> findByBarcode(String barcode);

  void deleteById(String id);

  boolean existsByBarcode(String barcode);

  List<Product> findAllByUserId(String userId, int page, int size);

  Optional<Product> findByBarcodeAndUserId(String barcode, String userId);

  boolean existsByBarcodeAndUserId(String barcode, String userId);

  List<Product> findAllByTenantId(String tenantId, int page, int size);

  Optional<Product> findByBarcodeAndTenantId(String barcode, String tenantId);

  List<Product> findAllByBarcodesAndTenantId(Set<String> barcodes, String tenantId);

  boolean existsByBarcodeAndTenantId(String barcode, String tenantId);

  long countActiveByTenantId(String tenantId);

  List<Product> findAllActiveByTenantId(String tenantId);

  List<Product> findDeliveryCatalog(String tenantId);

  boolean decreaseStock(String productId, String tenantId, BigDecimal quantity);

  BigDecimal decreaseStockUpTo(String productId, String tenantId, BigDecimal quantity);

  boolean increaseStock(String productId, String tenantId, BigDecimal quantity);
}
