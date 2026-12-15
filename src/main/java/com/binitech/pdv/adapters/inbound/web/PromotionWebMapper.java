package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.model.PromotionDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PromotionKindDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SavePromotionDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.WeekDayDTO;
import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.utils.enums.PromotionKind;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class PromotionWebMapper {

  private PromotionWebMapper() {}

  public static PromotionDTO toDto(Promotion promotion) {
    return new PromotionDTO()
        .id(promotion.getId())
        .name(promotion.getName())
        .kind(
            promotion.getKind() == null
                ? null
                : PromotionKindDTO.fromValue(promotion.getKind().name()))
        .productIds(List.copyOf(promotion.getProductIds()))
        .price(promotion.getPrice())
        .percent(promotion.getPercent())
        .buyQuantity(promotion.getBuyQuantity())
        .payQuantity(promotion.getPayQuantity())
        .startsAt(time(promotion.getStartsAt()))
        .endsAt(time(promotion.getEndsAt()))
        .weekdays(
            promotion.getWeekdays().stream()
                .sorted()
                .map(day -> WeekDayDTO.fromValue(day.name()))
                .toList())
        .active(promotion.isActive())
        .createdAt(time(promotion.getCreatedAt()));
  }

  public static Promotion toDomain(SavePromotionDTO dto) {
    Promotion promotion = new Promotion();
    promotion.setName(dto.getName());
    promotion.setKind(
        dto.getKind() == null ? null : PromotionKind.valueOf(dto.getKind().getValue()));
    promotion.setProductIds(dto.getProductIds());
    promotion.setPrice(dto.getPrice() == null ? 0 : dto.getPrice());
    promotion.setPercent(dto.getPercent() == null ? 0 : dto.getPercent());
    promotion.setBuyQuantity(dto.getBuyQuantity() == null ? 0 : dto.getBuyQuantity());
    promotion.setPayQuantity(dto.getPayQuantity() == null ? 0 : dto.getPayQuantity());
    promotion.setStartsAt(dto.getStartsAt() == null ? null : dto.getStartsAt().toInstant());
    promotion.setEndsAt(dto.getEndsAt() == null ? null : dto.getEndsAt().toInstant());
    promotion.setWeekdays(weekdays(dto.getWeekdays()));
    promotion.setActive(Boolean.TRUE.equals(dto.getActive()));
    return promotion;
  }

  private static Set<DayOfWeek> weekdays(List<WeekDayDTO> days) {
    Set<DayOfWeek> result = EnumSet.noneOf(DayOfWeek.class);
    if (days != null) {
      days.forEach(day -> result.add(DayOfWeek.valueOf(day.getValue())));
    }
    return result;
  }

  private static OffsetDateTime time(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
