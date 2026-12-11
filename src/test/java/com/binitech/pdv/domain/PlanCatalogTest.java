package com.binitech.pdv.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlanCatalogTest {

  @Test
  @DisplayName("getLimits resolve limites e tarifa-base de cada plano pago")
  void getLimits_paidPlans_shouldResolve() {
    assertEquals(new BigDecimal("99.00"), PlanCatalog.getLimits("starter").baseMonthlyFee());
    assertEquals(new BigDecimal("149.00"), PlanCatalog.getLimits("pro").baseMonthlyFee());
    assertEquals(new BigDecimal("349.00"), PlanCatalog.getLimits("enterprise").baseMonthlyFee());
    assertEquals(1, PlanCatalog.getLimits("starter").maxOperators());
    assertEquals(3, PlanCatalog.getLimits("pro").maxOperators());
    assertEquals(10, PlanCatalog.getLimits("enterprise").maxOperators());
    assertEquals(3000, PlanCatalog.getLimits("starter").maxProducts());
    assertEquals(10000, PlanCatalog.getLimits("pro").maxProducts());
    assertEquals(PlanCatalog.UNLIMITED, PlanCatalog.getLimits("enterprise").maxProducts());
    for (String plan : PlanCatalog.PAID_PLANS) {
      assertEquals(PlanCatalog.UNLIMITED, PlanCatalog.getLimits(plan).maxSalesPerMonth());
    }
  }

  @Test
  @DisplayName("getLimits é case-insensitive e rejeita plano desconhecido")
  void getLimits_caseInsensitiveAndUnknown() {
    assertEquals(3, PlanCatalog.getLimits("PRO").maxOperators());
    assertThrows(IllegalArgumentException.class, () -> PlanCatalog.getLimits("ouro"));
    assertThrows(IllegalArgumentException.class, () -> PlanCatalog.getLimits(null));
  }

  @Test
  @DisplayName("Plano cortesia (free) é ilimitado e grátis")
  void freePlan_shouldBeUnlimitedAndFree() {
    PlanCatalog.PlanLimits limits = PlanCatalog.getLimits(PlanCatalog.PLAN_FREE);
    assertEquals(Integer.MAX_VALUE, limits.maxProducts());
    assertEquals(Integer.MAX_VALUE, limits.maxSalesPerMonth());
    assertEquals(Integer.MAX_VALUE, limits.maxOperators());
    assertEquals(0, BigDecimal.ZERO.compareTo(limits.baseMonthlyFee()));
  }

  @Test
  @DisplayName("isFree identifica apenas o plano cortesia")
  void isFree_shouldDetectOnlyFree() {
    assertTrue(PlanCatalog.isFree("free"));
    assertTrue(PlanCatalog.isFree("FREE"));
    assertFalse(PlanCatalog.isFree("pro"));
    assertFalse(PlanCatalog.isFree(null));
  }
}
