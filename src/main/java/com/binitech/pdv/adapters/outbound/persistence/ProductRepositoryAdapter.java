package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.ProductDocument;
import com.binitech.pdv.adapters.outbound.persistence.mapper.PersistenceMapper;
import com.binitech.pdv.adapters.outbound.persistence.repository.SpringDataProductRepository;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.AggregationExpression;
import org.springframework.data.mongodb.core.aggregation.AggregationUpdate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
public class ProductRepositoryAdapter implements ProductRepositoryPort {

  private static final String FIELD_DESCRIPTION = "description";
  private static final String FIELD_STOCK = "stockQuantity";
  private static final String FIELD_TENANT = "tenantId";

  private final SpringDataProductRepository repository;
  private final PersistenceMapper mapper;
  private final MongoTemplate mongo;

  public ProductRepositoryAdapter(
      SpringDataProductRepository repository, PersistenceMapper mapper, MongoTemplate mongo) {
    this.repository = repository;
    this.mapper = mapper;
    this.mongo = mongo;
  }

  @Override
  @Caching(
      evict = {
        @CacheEvict(value = "product_by_id", key = "#productId"),
        @CacheEvict(value = "product_by_barcode", allEntries = true),
        @CacheEvict(value = "product_by_barcode_tenant", allEntries = true),
        @CacheEvict(value = "products_by_user", allEntries = true),
        @CacheEvict(value = "products_by_tenant", allEntries = true),
        @CacheEvict(value = "products_all", allEntries = true)
      })
  public boolean decreaseStock(String productId, String tenantId, BigDecimal quantity) {
    BigDecimal normalized = Objects.requireNonNull(quantity, "quantity");
    Decimal128 amount = decimal(normalized);
    Query query =
        Query.query(
            Criteria.where("_id")
                .is(productId)
                .and(FIELD_TENANT)
                .is(tenantId)
                .and(FIELD_STOCK)
                .gte(amount));
    return mongo
            .updateFirst(
                query,
                new Update().inc(FIELD_STOCK, decimal(normalized.negate())),
                ProductDocument.class)
            .getModifiedCount()
        == 1;
  }

  @Override
  @Caching(
      evict = {
        @CacheEvict(value = "product_by_id", key = "#productId"),
        @CacheEvict(value = "product_by_barcode", allEntries = true),
        @CacheEvict(value = "product_by_barcode_tenant", allEntries = true),
        @CacheEvict(value = "products_by_user", allEntries = true),
        @CacheEvict(value = "products_by_tenant", allEntries = true),
        @CacheEvict(value = "products_all", allEntries = true)
      })
  public BigDecimal decreaseStockUpTo(String productId, String tenantId, BigDecimal quantity) {
    AggregationExpression floorAtZero =
        context ->
            new Document(
                "$max",
                List.of(
                    decimal(BigDecimal.ZERO),
                    new Document("$subtract", List.of("$" + FIELD_STOCK, decimal(quantity)))));
    Document before =
        mongo.findAndModify(
            Query.query(Criteria.where("_id").is(productId).and(FIELD_TENANT).is(tenantId)),
            AggregationUpdate.update().set(FIELD_STOCK).toValue(floorAtZero),
            FindAndModifyOptions.options().returnNew(false),
            Document.class,
            mongo.getCollectionName(ProductDocument.class));
    if (before == null) {
      return Quantity.ZERO;
    }
    return stockOf(before.get(FIELD_STOCK)).max(BigDecimal.ZERO).min(quantity);
  }

  private static BigDecimal stockOf(Object value) {
    return switch (value) {
      case Decimal128 decimal -> Quantity.orZero(decimal.bigDecimalValue());
      case Number number -> Quantity.orZero(new BigDecimal(number.toString()));
      case String text when !text.isBlank() -> Quantity.orZero(new BigDecimal(text));
      case null, default -> Quantity.ZERO;
    };
  }

  @Override
  @Caching(
      evict = {
        @CacheEvict(value = "product_by_id", key = "#productId"),
        @CacheEvict(value = "product_by_barcode", allEntries = true),
        @CacheEvict(value = "product_by_barcode_tenant", allEntries = true),
        @CacheEvict(value = "products_by_user", allEntries = true),
        @CacheEvict(value = "products_by_tenant", allEntries = true),
        @CacheEvict(value = "products_all", allEntries = true)
      })
  public boolean increaseStock(String productId, String tenantId, BigDecimal quantity) {
    Query query = Query.query(Criteria.where("_id").is(productId).and(FIELD_TENANT).is(tenantId));
    return mongo
            .updateFirst(
                query, new Update().inc(FIELD_STOCK, decimal(quantity)), ProductDocument.class)
            .getModifiedCount()
        == 1;
  }

  @Override
  @Caching(
      evict = {
        @CacheEvict(
            value = "product_by_id",
            key = "#product.id",
            condition = "#product.id != null"),
        @CacheEvict(value = "product_by_barcode", allEntries = true),
        @CacheEvict(value = "product_by_barcode_tenant", allEntries = true),
        @CacheEvict(value = "products_by_user", allEntries = true),
        @CacheEvict(value = "products_by_tenant", allEntries = true),
        @CacheEvict(value = "products_all", allEntries = true)
      })
  public Product save(Product product) {
    var document = mapper.toDocument(product);
    var saved = repository.save(document);
    return mapper.toDomain(saved);
  }

  @Override
  @CacheEvict(
      value = {
        "product_by_id",
        "product_by_barcode",
        "product_by_barcode_tenant",
        "products_by_user",
        "products_by_tenant",
        "products_all"
      },
      allEntries = true)
  public List<Product> saveAll(List<Product> products) {
    return repository.saveAll(products.stream().map(mapper::toDocument).toList()).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  @Cacheable(value = "product_by_id", key = "#id", unless = "#result == null")
  public Optional<Product> findById(String id) {
    return repository.findById(id).map(mapper::toDomain);
  }

  @Override
  public Optional<Product> findByBarcode(String barcode) {
    return repository.findByBarcode(barcode).map(mapper::toDomain);
  }

  @Override
  @Caching(
      evict = {
        @CacheEvict(value = "product_by_id", key = "#id"),
        @CacheEvict(value = "product_by_barcode", allEntries = true),
        @CacheEvict(value = "product_by_barcode_tenant", allEntries = true),
        @CacheEvict(value = "products_by_user", allEntries = true),
        @CacheEvict(value = "products_by_tenant", allEntries = true),
        @CacheEvict(value = "products_all", allEntries = true)
      })
  public void deleteById(String id) {
    repository.deleteById(id);
  }

  @Override
  public boolean existsByBarcode(String barcode) {
    return repository.existsByBarcode(barcode);
  }

  @Override
  @Cacheable(value = "products_by_user", key = "#userId + ':' + #page + ':' + #size")
  public List<Product> findAllByUserId(String userId, int page, int size) {
    return repository
        .findAllByUserId(userId, PageRequest.of(page, size, Sort.by(FIELD_DESCRIPTION).ascending()))
        .stream()
        .map(mapper::toDomain)
        .collect(Collectors.toCollection(ArrayList::new));
  }

  @Override
  @Cacheable(
      value = "product_by_barcode",
      key = "#barcode + ':' + #userId",
      unless = "#result == null")
  public Optional<Product> findByBarcodeAndUserId(String barcode, String userId) {
    return repository.findByBarcodeAndUserId(barcode, userId).map(mapper::toDomain);
  }

  @Override
  public boolean existsByBarcodeAndUserId(String barcode, String userId) {
    return repository.existsByBarcodeAndUserId(barcode, userId);
  }

  @Override
  @Cacheable(value = "products_by_tenant", key = "#tenantId + ':' + #page + ':' + #size")
  public List<Product> findAllByTenantId(String tenantId, int page, int size) {
    return repository
        .findAllByTenantId(
            tenantId, PageRequest.of(page, size, Sort.by(FIELD_DESCRIPTION).ascending()))
        .stream()
        .map(mapper::toDomain)
        .collect(Collectors.toCollection(ArrayList::new));
  }

  @Override
  @Cacheable(
      value = "product_by_barcode_tenant",
      key = "#barcode + ':' + #tenantId",
      unless = "#result == null")
  public Optional<Product> findByBarcodeAndTenantId(String barcode, String tenantId) {
    return repository.findByBarcodeAndTenantId(barcode, tenantId).map(mapper::toDomain);
  }

  @Override
  public List<Product> findAllByBarcodesAndTenantId(Set<String> barcodes, String tenantId) {
    if (barcodes == null || barcodes.isEmpty()) return List.of();
    return repository.findAllByTenantIdAndBarcodeIn(tenantId, barcodes).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public boolean existsByBarcodeAndTenantId(String barcode, String tenantId) {
    return repository.existsByBarcodeAndTenantId(barcode, tenantId);
  }

  @Override
  public List<Product> findAllActiveByTenantId(String tenantId) {
    return repository.findAllByTenantIdAndActiveTrue(tenantId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public long countActiveByTenantId(String tenantId) {
    return repository.countByTenantIdAndActiveTrue(tenantId);
  }

  @Override
  public List<Product> findDeliveryCatalog(String tenantId) {
    return repository.findAllByTenantIdAndActiveTrueAndDeliveryVisibleTrue(tenantId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  private static Decimal128 decimal(BigDecimal value) {
    return new Decimal128(value.setScale(Quantity.SCALE, RoundingMode.HALF_UP));
  }
}
