package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.DeliveryCouponDocument;
import com.binitech.pdv.application.ports.outbound.DeliveryCouponRepositoryPort;
import com.binitech.pdv.domain.DeliveryCoupon;
import com.binitech.pdv.utils.enums.CouponKind;
import java.util.List;
import java.util.Optional;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.BasicQuery;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
public class DeliveryCouponRepositoryAdapter implements DeliveryCouponRepositoryPort {

  private static final String TENANT = "tenantId";
  private static final String USES = "uses";
  private static final int LIST_LIMIT = 200;

  private final MongoTemplate mongo;

  public DeliveryCouponRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public List<DeliveryCoupon> findByTenantId(String tenantId) {
    Query query =
        Query.query(Criteria.where(TENANT).is(tenantId))
            .with(Sort.by(Sort.Direction.DESC, "createdAt"))
            .limit(LIST_LIMIT);
    return mongo.find(query, DeliveryCouponDocument.class).stream()
        .map(DeliveryCouponRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public Optional<DeliveryCoupon> findById(String id, String tenantId) {
    Query query = Query.query(Criteria.where("_id").is(id).and(TENANT).is(tenantId));
    return Optional.ofNullable(mongo.findOne(query, DeliveryCouponDocument.class))
        .map(DeliveryCouponRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<DeliveryCoupon> findByCode(String tenantId, String code) {
    Query query = Query.query(Criteria.where(TENANT).is(tenantId).and("code").is(code));
    return Optional.ofNullable(mongo.findOne(query, DeliveryCouponDocument.class))
        .map(DeliveryCouponRepositoryAdapter::toDomain);
  }

  @Override
  public DeliveryCoupon save(DeliveryCoupon coupon) {
    return toDomain(mongo.save(toDocument(coupon)));
  }

  @Override
  public boolean registerUse(String id, String tenantId) {
    Document filter =
        new Document("_id", id)
            .append(TENANT, tenantId)
            .append("active", true)
            .append(
                "$or",
                List.of(
                    new Document("maxUses", null),
                    new Document("$expr", new Document("$lt", List.of("$uses", "$maxUses")))));
    return mongo
            .updateFirst(
                new BasicQuery(filter), new Update().inc(USES, 1), DeliveryCouponDocument.class)
            .getModifiedCount()
        == 1;
  }

  @Override
  public void releaseUse(String id, String tenantId) {
    Query query =
        Query.query(Criteria.where("_id").is(id).and(TENANT).is(tenantId).and(USES).gt(0));
    mongo.updateFirst(query, new Update().inc(USES, -1), DeliveryCouponDocument.class);
  }

  private static DeliveryCouponDocument toDocument(DeliveryCoupon coupon) {
    return DeliveryCouponDocument.builder()
        .id(coupon.getId())
        .tenantId(coupon.getTenantId())
        .code(coupon.getCode())
        .kind(coupon.getKind() == null ? null : coupon.getKind().name())
        .value(coupon.getValue())
        .minimumOrder(coupon.getMinimumOrder())
        .startsOn(coupon.getStartsOn())
        .endsOn(coupon.getEndsOn())
        .maxUses(coupon.getMaxUses())
        .uses(coupon.getUses())
        .active(coupon.isActive())
        .createdAt(coupon.getCreatedAt())
        .build();
  }

  private static DeliveryCoupon toDomain(DeliveryCouponDocument document) {
    DeliveryCoupon coupon = new DeliveryCoupon();
    coupon.setId(document.getId());
    coupon.setTenantId(document.getTenantId());
    coupon.setCode(document.getCode());
    coupon.setKind(
        CouponKind.FIXED.name().equals(document.getKind()) ? CouponKind.FIXED : CouponKind.PERCENT);
    coupon.setValue(document.getValue());
    coupon.setMinimumOrder(document.getMinimumOrder());
    coupon.setStartsOn(document.getStartsOn());
    coupon.setEndsOn(document.getEndsOn());
    coupon.setMaxUses(document.getMaxUses());
    coupon.setUses(document.getUses());
    coupon.setActive(document.isActive());
    coupon.setCreatedAt(document.getCreatedAt());
    return coupon;
  }
}
