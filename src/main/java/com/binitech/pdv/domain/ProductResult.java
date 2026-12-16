package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.AbcClass;
import com.binitech.pdv.utils.enums.ProductUnit;
import java.math.BigDecimal;

public record ProductResult(
    String productId,
    String description,
    ProductUnit unit,
    BigDecimal quantity,
    double revenue,
    double cost,
    double profit,
    boolean withoutCost,
    AbcClass revenueClass,
    AbcClass profitClass) {

  ProductResult classified(AbcClass byRevenue, AbcClass byProfit) {
    return new ProductResult(
        productId,
        description,
        unit,
        quantity,
        revenue,
        cost,
        profit,
        withoutCost,
        byRevenue,
        byProfit);
  }
}
