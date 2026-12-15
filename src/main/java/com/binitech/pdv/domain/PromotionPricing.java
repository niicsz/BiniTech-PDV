package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.ProductUnit;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class PromotionPricing {

  public static final PromotionPricing NONE = new PromotionPricing(List.of(), List.of());

  private final List<Promotion> all;
  private final List<Promotion> running;

  private PromotionPricing(List<Promotion> all, List<Promotion> running) {
    this.all = all;
    this.running = running;
  }

  public record Applied(
      String promotionId,
      String promotionName,
      double unitPrice,
      double promotionDiscount,
      double saving) {}

  public static PromotionPricing at(List<Promotion> promotions, Instant at, ZoneId zone) {
    if (promotions == null || promotions.isEmpty()) {
      return NONE;
    }
    return new PromotionPricing(
        promotions,
        promotions.stream()
            .filter(Objects::nonNull)
            .filter(p -> p.runsAt(at, zone))
            .sorted(
                Comparator.comparing(
                        Promotion::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(
                        Promotion::getId, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList());
  }

  public List<Promotion> running() {
    return running;
  }

  public Optional<Applied> best(
      String productId, double regularPrice, BigDecimal quantity, ProductUnit unit) {
    Applied best = null;
    for (Promotion promotion : running) {
      if (!promotion.covers(productId)) {
        continue;
      }
      Optional<Promotion.Price> price = promotion.priceFor(regularPrice, quantity, unit);
      if (price.isPresent()
          && (best == null || Money.compare(price.get().saving(), best.saving()) > 0)) {
        best =
            new Applied(
                promotion.getId(),
                promotion.getName(),
                price.get().unitPrice(),
                price.get().promotionDiscount(),
                price.get().saving());
      }
    }
    return Optional.ofNullable(best);
  }

  public Optional<Promotion> find(String promotionId) {
    return all.stream().filter(p -> Objects.equals(p.getId(), promotionId)).findFirst();
  }
}
