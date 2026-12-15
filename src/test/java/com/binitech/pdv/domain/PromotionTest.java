package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.ProductUnit;
import com.binitech.pdv.utils.enums.PromotionKind;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PromotionTest {

  private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
  private static final Instant WEDNESDAY_NOON = Instant.parse("2026-12-16T15:00:00Z");

  static Promotion promotion(String id, PromotionKind kind, String... productIds) {
    Promotion promotion = new Promotion();
    promotion.setId(id);
    promotion.setName("Promo " + id);
    promotion.setKind(kind);
    promotion.setProductIds(List.of(productIds));
    promotion.setStartsAt(Instant.parse("2026-12-01T03:00:00Z"));
    promotion.setActive(true);
    promotion.setCreatedAt(Instant.parse("2026-12-01T03:00:00Z"));
    return promotion;
  }

  @Test
  @DisplayName("Preço promocional troca o preço da unidade")
  void fixedPriceReplacesUnitPrice() {
    Promotion promotion = promotion("a", PromotionKind.FIXED_PRICE, "p1");
    promotion.setPrice(8.5);

    Promotion.Price price = promotion.priceFor(10.0, Quantity.of(3), ProductUnit.UN).orElseThrow();

    assertThat(price.unitPrice()).isEqualTo(8.5);
    assertThat(price.promotionDiscount()).isZero();
    assertThat(price.saving()).isEqualTo(4.5);
  }

  @Test
  @DisplayName("Preço promocional maior que o normal não vale")
  void fixedPriceAboveRegularIsIgnored() {
    Promotion promotion = promotion("a", PromotionKind.FIXED_PRICE, "p1");
    promotion.setPrice(12.0);

    assertThat(promotion.priceFor(10.0, Quantity.of(1), ProductUnit.UN)).isEmpty();
  }

  @Test
  @DisplayName("Desconto em porcentagem arredonda o centavo para cima a partir da metade")
  void percentRoundsHalfUp() {
    Promotion promotion = promotion("a", PromotionKind.PERCENT_OFF, "p1");
    promotion.setPercent(10);

    assertThat(promotion.priceFor(8.55, Quantity.of(1), ProductUnit.UN).orElseThrow().unitPrice())
        .isEqualTo(7.70);
    assertThat(promotion.priceFor(12.34, Quantity.of(1), ProductUnit.UN).orElseThrow().unitPrice())
        .isEqualTo(11.11);
  }

  @Test
  @DisplayName("Desconto em porcentagem vale para produto por peso")
  void percentWorksByWeight() {
    Promotion promotion = promotion("a", PromotionKind.PERCENT_OFF, "p1");
    promotion.setPercent(20);

    Promotion.Price price =
        promotion.priceFor(39.90, new BigDecimal("0.350"), ProductUnit.KG).orElseThrow();

    assertThat(price.unitPrice()).isEqualTo(31.92);
    assertThat(price.saving()).isEqualTo(2.80);
  }

  @Test
  @DisplayName("Leve 3 pague 2 dá uma unidade de graça a cada 3")
  void buyThreePayTwo() {
    Promotion promotion = promotion("a", PromotionKind.BUY_X_PAY_Y, "p1");
    promotion.setBuyQuantity(3);
    promotion.setPayQuantity(2);

    assertThat(promotion.priceFor(4.99, Quantity.of(2), ProductUnit.UN)).isEmpty();
    Promotion.Price seven = promotion.priceFor(4.99, Quantity.of(7), ProductUnit.UN).orElseThrow();
    assertThat(seven.unitPrice()).isEqualTo(4.99);
    assertThat(seven.promotionDiscount()).isEqualTo(9.98);
  }

  @Test
  @DisplayName("Leve e pague não vale para produto por peso")
  void buyAndPayIgnoresWeight() {
    Promotion promotion = promotion("a", PromotionKind.BUY_X_PAY_Y, "p1");
    promotion.setBuyQuantity(2);
    promotion.setPayQuantity(1);

    assertThat(promotion.priceFor(10.0, new BigDecimal("3.000"), ProductUnit.KG)).isEmpty();
  }

  @Test
  @DisplayName("Promoção só vale dentro do período, nos dias escolhidos e quando ativa")
  void runsOnlyInsideTheWindow() {
    Promotion promotion = promotion("a", PromotionKind.PERCENT_OFF, "p1");
    promotion.setPercent(10);
    promotion.setEndsAt(Instant.parse("2026-12-20T03:00:00Z"));

    assertThat(promotion.runsAt(WEDNESDAY_NOON, SAO_PAULO)).isTrue();
    assertThat(promotion.runsAt(Instant.parse("2026-12-20T03:00:00Z"), SAO_PAULO)).isFalse();
    assertThat(promotion.runsAt(Instant.parse("2026-11-30T12:00:00Z"), SAO_PAULO)).isFalse();

    promotion.setWeekdays(Set.of(DayOfWeek.TUESDAY));
    assertThat(promotion.runsAt(WEDNESDAY_NOON, SAO_PAULO)).isFalse();
    assertThat(promotion.runsAt(Instant.parse("2026-12-17T02:30:00Z"), SAO_PAULO))
        .as("23:30 de quarta em Brasília ainda é quarta")
        .isFalse();
    promotion.setWeekdays(Set.of(DayOfWeek.WEDNESDAY));
    assertThat(promotion.runsAt(Instant.parse("2026-12-17T02:30:00Z"), SAO_PAULO)).isTrue();

    promotion.setActive(false);
    assertThat(promotion.runsAt(WEDNESDAY_NOON, SAO_PAULO)).isFalse();
  }

  @Test
  @DisplayName("Valida as regras de cada tipo")
  void validatesEachKind() {
    Promotion fixed = promotion("a", PromotionKind.FIXED_PRICE, "p1", "p2");
    fixed.setPrice(5);
    assertThatThrownBy(fixed::validate)
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("um produto só");

    Promotion percent = promotion("b", PromotionKind.PERCENT_OFF, "p1");
    percent.setPercent(95);
    assertThatThrownBy(percent::validate).hasMessageContaining("entre 1% e 90%");

    Promotion buy = promotion("c", PromotionKind.BUY_X_PAY_Y, "p1");
    buy.setBuyQuantity(3);
    buy.setPayQuantity(3);
    assertThatThrownBy(buy::validate).hasMessageContaining("pagar menos unidades");

    Promotion period = promotion("d", PromotionKind.PERCENT_OFF, "p1");
    period.setPercent(10);
    period.setEndsAt(period.getStartsAt());
    assertThatThrownBy(period::validate).hasMessageContaining("depois do início");
  }

  @Test
  @DisplayName("Entre duas promoções do mesmo produto vale a que dá mais desconto")
  void pricingPicksTheBestSaving() {
    Promotion percent = promotion("a", PromotionKind.PERCENT_OFF, "p1", "p2");
    percent.setPercent(10);
    Promotion buy = promotion("b", PromotionKind.BUY_X_PAY_Y, "p1");
    buy.setBuyQuantity(3);
    buy.setPayQuantity(2);
    PromotionPricing pricing =
        PromotionPricing.at(List.of(percent, buy), WEDNESDAY_NOON, SAO_PAULO);

    assertThat(pricing.best("p1", 10.0, Quantity.of(2), ProductUnit.UN).orElseThrow().promotionId())
        .isEqualTo("a");
    assertThat(pricing.best("p1", 10.0, Quantity.of(3), ProductUnit.UN).orElseThrow().promotionId())
        .isEqualTo("b");
    assertThat(pricing.best("p3", 10.0, Quantity.of(3), ProductUnit.UN)).isEmpty();
  }
}
