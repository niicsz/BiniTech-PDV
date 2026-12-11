package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.CouponKind;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DeliveryCouponTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

  private static DeliveryCoupon coupon(CouponKind kind, double value) {
    DeliveryCoupon coupon = new DeliveryCoupon();
    coupon.setCode("BEMVINDO");
    coupon.setKind(kind);
    coupon.setValue(value);
    coupon.setActive(true);
    return coupon;
  }

  @Test
  @DisplayName("Código vira maiúsculo e só aceita letras, números e hífen")
  void normalizesCode() {
    assertThat(DeliveryCoupon.normalizeCode("  bem-vindo10 ")).isEqualTo("BEM-VINDO10");
    String withSpace = "bem vindo";
    assertThatThrownBy(() -> DeliveryCoupon.normalizeCode(withSpace))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> DeliveryCoupon.normalizeCode("ab"))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> DeliveryCoupon.normalizeCode(null))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("Desconto em porcentagem arredonda no centavo; em reais nunca zera o pedido")
  void computesDiscount() {
    assertThat(coupon(CouponKind.PERCENT, 10).discountFor(37.45)).isEqualTo(3.75);
    assertThat(coupon(CouponKind.FIXED, 5).discountFor(37.45)).isEqualTo(5.0);
    assertThat(coupon(CouponKind.FIXED, 50).discountFor(20.0)).isEqualTo(19.99);
    assertThat(coupon(CouponKind.PERCENT, 10).description()).isEqualTo("10% de desconto");
    assertThat(coupon(CouponKind.FIXED, 5).description()).isEqualTo("R$ 5,00 de desconto");
  }

  @Test
  @DisplayName(
      "Cadastro recusa porcentagem fora de 1 a 90, valor zero, datas trocadas e limite zero")
  void validatesRules() {
    DeliveryCoupon tooMuch = coupon(CouponKind.PERCENT, 95);
    assertThatThrownBy(tooMuch::validate).isInstanceOf(BusinessException.class);
    DeliveryCoupon zero = coupon(CouponKind.FIXED, 0);
    assertThatThrownBy(zero::validate).isInstanceOf(BusinessException.class);
    DeliveryCoupon dates = coupon(CouponKind.FIXED, 5);
    dates.setStartsOn(TODAY);
    dates.setEndsOn(TODAY.minusDays(1));
    assertThatThrownBy(dates::validate).isInstanceOf(BusinessException.class);
    DeliveryCoupon limit = coupon(CouponKind.FIXED, 5);
    limit.setMaxUses(0);
    assertThatThrownBy(limit::validate).isInstanceOf(BusinessException.class);
    DeliveryCoupon noKind = coupon(null, 5);
    assertThatThrownBy(noKind::validate).isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("Uso recusa cupom desativado, fora do período, esgotado ou abaixo do mínimo")
  void ensuresUsable() {
    DeliveryCoupon ok = coupon(CouponKind.PERCENT, 10);
    ok.setStartsOn(TODAY);
    ok.setEndsOn(TODAY);
    ok.setMinimumOrder(30);
    ok.setMaxUses(2);
    ok.setUses(1);
    ok.ensureUsable(TODAY, 30);

    DeliveryCoupon inactive = coupon(CouponKind.PERCENT, 10);
    inactive.setActive(false);
    assertThatThrownBy(() -> inactive.ensureUsable(TODAY, 50))
        .hasMessageContaining("não está valendo");
    LocalDate tomorrow = TODAY.plusDays(1);
    assertThatThrownBy(() -> ok.ensureUsable(tomorrow, 50))
        .hasMessageContaining("não está valendo");
    assertThatThrownBy(() -> ok.ensureUsable(TODAY, 29.99)).hasMessageContaining("R$ 30,00");
    ok.setUses(2);
    assertThatThrownBy(() -> ok.ensureUsable(TODAY, 50)).hasMessageContaining("máximo");
  }
}
