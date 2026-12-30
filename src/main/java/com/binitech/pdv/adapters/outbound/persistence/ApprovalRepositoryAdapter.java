package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.ApprovalDocument;
import com.binitech.pdv.adapters.outbound.persistence.document.ApprovalSettingsDocument;
import com.binitech.pdv.adapters.outbound.persistence.document.ManagerPinDocument;
import com.binitech.pdv.application.ports.outbound.ApprovalRepositoryPort;
import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.ApprovalSettings;
import com.binitech.pdv.domain.ManagerPin;
import com.binitech.pdv.utils.enums.ApprovalAction;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
public class ApprovalRepositoryAdapter implements ApprovalRepositoryPort {

  private static final String ID = "_id";
  private static final String TENANT = "tenantId";
  private static final String FAILURES = "failures";
  private static final String FAILURES_EXPIRE_AT = "failuresExpireAt";
  private static final String USED_AT = "usedAt";
  private static final String SALE_ID = "saleId";
  private static final String CREATED_AT = "createdAt";
  private static final int LIST_LIMIT = 500;

  private final MongoTemplate mongo;

  public ApprovalRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public ApprovalSettings findSettings(String tenantId) {
    if (tenantId == null) {
      return ApprovalSettings.defaults(null);
    }
    ApprovalSettingsDocument document = mongo.findById(tenantId, ApprovalSettingsDocument.class);
    return document == null ? ApprovalSettings.defaults(tenantId) : toDomain(document);
  }

  @Override
  public ApprovalSettings saveSettings(ApprovalSettings settings) {
    return toDomain(
        mongo.save(
            ApprovalSettingsDocument.builder()
                .tenantId(settings.tenantId())
                .enabled(settings.enabled())
                .discountLimitPercent(settings.discountLimitPercent())
                .guardRemoval(settings.guardRemoval())
                .reviewOffline(settings.reviewOffline())
                .guardCredit(settings.guardCredit())
                .updatedAt(settings.updatedAt())
                .build()));
  }

  @Override
  public Set<String> findUserIdsWithPin(String tenantId) {
    return mongo
        .find(Query.query(Criteria.where(TENANT).is(tenantId)), ManagerPinDocument.class)
        .stream()
        .map(ManagerPinDocument::getUserId)
        .collect(Collectors.toSet());
  }

  @Override
  public Optional<ManagerPin> findPin(String userId, String tenantId) {
    return Optional.ofNullable(mongo.findOne(owned(userId, tenantId), ManagerPinDocument.class))
        .map(d -> new ManagerPin(d.getUserId(), d.getTenantId(), d.getHash(), d.getUpdatedAt()));
  }

  @Override
  public void savePin(ManagerPin pin) {
    mongo.save(
        ManagerPinDocument.builder()
            .userId(pin.userId())
            .tenantId(pin.tenantId())
            .hash(pin.hash())
            .updatedAt(pin.updatedAt())
            .build());
  }

  @Override
  public OptionalInt registerAttempt(String userId, String tenantId, Instant now) {
    mongo.updateFirst(
        owned(userId, tenantId).addCriteria(Criteria.where(FAILURES_EXPIRE_AT).lte(now)),
        new Update().set(FAILURES, 0).unset(FAILURES_EXPIRE_AT),
        ManagerPinDocument.class);
    ManagerPinDocument updated =
        mongo.findAndModify(
            owned(userId, tenantId)
                .addCriteria(Criteria.where(FAILURES).lt(ManagerPin.MAX_FAILURES)),
            new Update().inc(FAILURES, 1).set(FAILURES_EXPIRE_AT, now.plus(ManagerPin.LOCK)),
            FindAndModifyOptions.options().returnNew(true),
            ManagerPinDocument.class);
    return updated == null ? OptionalInt.empty() : OptionalInt.of(updated.getFailures());
  }

  @Override
  public void clearAttempts(String userId, String tenantId) {
    mongo.updateFirst(
        owned(userId, tenantId),
        new Update().set(FAILURES, 0).unset(FAILURES_EXPIRE_AT),
        ManagerPinDocument.class);
  }

  @Override
  public boolean insert(Approval approval) {
    try {
      mongo.insert(toDocument(approval));
      return true;
    } catch (DuplicateKeyException _) {
      return false;
    }
  }

  @Override
  public Optional<Approval> find(String id, String tenantId) {
    return Optional.ofNullable(mongo.findOne(owned(id, tenantId), ApprovalDocument.class))
        .map(ApprovalRepositoryAdapter::toDomain);
  }

  @Override
  public boolean markUsed(String id, String tenantId, Instant now, boolean acceptExpired) {
    Query query = owned(id, tenantId).addCriteria(Criteria.where(USED_AT).is(null));
    if (!acceptExpired) {
      query.addCriteria(Criteria.where("expiresAt").gt(now));
    }
    return mongo
            .updateFirst(query, Update.update(USED_AT, now), ApprovalDocument.class)
            .getModifiedCount()
        == 1;
  }

  @Override
  public void release(String id, String tenantId) {
    mongo.updateFirst(
        owned(id, tenantId).addCriteria(Criteria.where(SALE_ID).is(null)),
        new Update().unset(USED_AT),
        ApprovalDocument.class);
  }

  @Override
  public void attachSale(String id, String tenantId, String saleId) {
    mongo.updateFirst(owned(id, tenantId), Update.update(SALE_ID, saleId), ApprovalDocument.class);
  }

  @Override
  public List<Approval> findByPeriod(
      String tenantId, Instant startInclusive, Instant endExclusive) {
    Query query =
        Query.query(
                Criteria.where(TENANT)
                    .is(tenantId)
                    .and(CREATED_AT)
                    .gte(startInclusive)
                    .lt(endExclusive))
            .with(Sort.by(Sort.Direction.DESC, CREATED_AT))
            .limit(LIST_LIMIT);
    return mongo.find(query, ApprovalDocument.class).stream()
        .map(ApprovalRepositoryAdapter::toDomain)
        .toList();
  }

  private static Query owned(String id, String tenantId) {
    return Query.query(Criteria.where(ID).is(id).and(TENANT).is(tenantId));
  }

  private static ApprovalSettings toDomain(ApprovalSettingsDocument document) {
    return new ApprovalSettings(
        document.getTenantId(),
        document.isEnabled(),
        document.getDiscountLimitPercent(),
        document.isGuardRemoval(),
        document.isReviewOffline(),
        !Boolean.FALSE.equals(document.getGuardCredit()),
        document.getUpdatedAt());
  }

  private static ApprovalDocument toDocument(Approval approval) {
    return ApprovalDocument.builder()
        .id(approval.id())
        .tenantId(approval.tenantId())
        .action(approval.action().name())
        .operatorId(approval.operatorId())
        .operatorName(approval.operatorName())
        .managerId(approval.managerId())
        .managerName(approval.managerName())
        .total(approval.total())
        .discount(approval.discount())
        .description(approval.description())
        .createdAt(approval.createdAt())
        .expiresAt(approval.expiresAt())
        .usedAt(approval.usedAt())
        .saleId(approval.saleId())
        .customerName(approval.customerName())
        .targetSaleId(approval.targetSaleId())
        .build();
  }

  private static Approval toDomain(ApprovalDocument document) {
    return new Approval(
        document.getId(),
        document.getTenantId(),
        ApprovalAction.valueOf(document.getAction()),
        document.getOperatorId(),
        document.getOperatorName(),
        document.getManagerId(),
        document.getManagerName(),
        document.getTotal(),
        document.getDiscount(),
        document.getDescription(),
        document.getCreatedAt(),
        document.getExpiresAt(),
        document.getUsedAt(),
        document.getSaleId(),
        document.getCustomerName(),
        document.getTargetSaleId());
  }
}
