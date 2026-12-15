package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.PromotionDocument;
import com.binitech.pdv.application.ports.outbound.PromotionRepositoryPort;
import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.utils.enums.PromotionKind;
import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

@Component
public class PromotionRepositoryAdapter implements PromotionRepositoryPort {

  private static final String TENANT = "tenantId";
  private static final int LIST_LIMIT = 300;

  private final MongoTemplate mongo;

  public PromotionRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public List<Promotion> findByTenantId(String tenantId) {
    Query query =
        Query.query(Criteria.where(TENANT).is(tenantId))
            .with(Sort.by(Sort.Direction.DESC, "createdAt"))
            .limit(LIST_LIMIT);
    return mongo.find(query, PromotionDocument.class).stream()
        .map(PromotionRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public Optional<Promotion> findById(String id, String tenantId) {
    Query query = Query.query(Criteria.where("_id").is(id).and(TENANT).is(tenantId));
    return Optional.ofNullable(mongo.findOne(query, PromotionDocument.class))
        .map(PromotionRepositoryAdapter::toDomain);
  }

  @Override
  public Promotion save(Promotion promotion) {
    return toDomain(mongo.save(toDocument(promotion)));
  }

  private static PromotionDocument toDocument(Promotion promotion) {
    return PromotionDocument.builder()
        .id(promotion.getId())
        .tenantId(promotion.getTenantId())
        .name(promotion.getName())
        .kind(promotion.getKind() == null ? null : promotion.getKind().name())
        .productIds(List.copyOf(promotion.getProductIds()))
        .price(promotion.getPrice())
        .percent(promotion.getPercent())
        .buyQuantity(promotion.getBuyQuantity())
        .payQuantity(promotion.getPayQuantity())
        .startsAt(promotion.getStartsAt())
        .endsAt(promotion.getEndsAt())
        .weekdays(promotion.getWeekdays().stream().sorted().map(DayOfWeek::name).toList())
        .active(promotion.isActive())
        .createdAt(promotion.getCreatedAt())
        .updatedAt(promotion.getUpdatedAt())
        .build();
  }

  private static Promotion toDomain(PromotionDocument document) {
    Promotion promotion = new Promotion();
    promotion.setId(document.getId());
    promotion.setTenantId(document.getTenantId());
    promotion.setName(document.getName());
    promotion.setKind(kindOf(document.getKind()));
    promotion.setProductIds(document.getProductIds());
    promotion.setPrice(document.getPrice());
    promotion.setPercent(document.getPercent());
    promotion.setBuyQuantity(document.getBuyQuantity());
    promotion.setPayQuantity(document.getPayQuantity());
    promotion.setStartsAt(document.getStartsAt());
    promotion.setEndsAt(document.getEndsAt());
    promotion.setWeekdays(weekdaysOf(document.getWeekdays()));
    promotion.setActive(document.isActive());
    promotion.setCreatedAt(document.getCreatedAt());
    promotion.setUpdatedAt(document.getUpdatedAt());
    return promotion;
  }

  private static PromotionKind kindOf(String kind) {
    return Arrays.stream(PromotionKind.values())
        .filter(k -> k.name().equals(kind))
        .findFirst()
        .orElse(null);
  }

  private static Set<DayOfWeek> weekdaysOf(List<String> names) {
    if (names == null || names.isEmpty()) {
      return EnumSet.noneOf(DayOfWeek.class);
    }
    Set<String> known =
        Arrays.stream(DayOfWeek.values()).map(DayOfWeek::name).collect(Collectors.toSet());
    return names.stream()
        .filter(known::contains)
        .map(DayOfWeek::valueOf)
        .collect(Collectors.toCollection(() -> EnumSet.noneOf(DayOfWeek.class)));
  }
}
