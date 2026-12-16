package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.AbcClass;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

public final class AbcCurve {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal A_LIMIT = BigDecimal.valueOf(80);
  private static final BigDecimal B_LIMIT = BigDecimal.valueOf(95);
  private static final Comparator<ProductResult> BY_NAME =
      Comparator.comparing(
              ProductResult::description, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
          .thenComparing(ProductResult::productId, Comparator.nullsLast(Comparator.naturalOrder()));

  private AbcCurve() {}

  public static List<ProductResult> classify(List<ProductResult> products) {
    Map<ProductResult, AbcClass> byRevenue = classes(products, ProductResult::revenue);
    Map<ProductResult, AbcClass> byProfit = classes(products, ProductResult::profit);
    return sorted(products, ProductResult::revenue).stream()
        .map(product -> product.classified(byRevenue.get(product), byProfit.get(product)))
        .toList();
  }

  private static List<ProductResult> sorted(
      List<ProductResult> products, ToDoubleFunction<ProductResult> value) {
    return products.stream()
        .sorted(Comparator.comparingDouble(value).reversed().thenComparing(BY_NAME))
        .toList();
  }

  private static Map<ProductResult, AbcClass> classes(
      List<ProductResult> products, ToDoubleFunction<ProductResult> value) {
    BigDecimal total =
        products.stream()
            .map(product -> Money.of(value.applyAsDouble(product)).max(BigDecimal.ZERO))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    Map<ProductResult, AbcClass> classes = new HashMap<>();
    BigDecimal before = BigDecimal.ZERO;
    for (ProductResult product : sorted(products, value)) {
      BigDecimal amount = Money.of(value.applyAsDouble(product)).max(BigDecimal.ZERO);
      classes.put(product, classOf(before, amount, total));
      before = before.add(amount);
    }
    return classes;
  }

  private static AbcClass classOf(BigDecimal before, BigDecimal amount, BigDecimal total) {
    if (amount.signum() == 0) {
      return AbcClass.C;
    }
    BigDecimal reached = before.multiply(HUNDRED);
    if (reached.compareTo(total.multiply(A_LIMIT)) < 0) {
      return AbcClass.A;
    }
    return reached.compareTo(total.multiply(B_LIMIT)) < 0 ? AbcClass.B : AbcClass.C;
  }
}
