package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ProductUnit;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record SalesResult(IncomeStatement statement, List<ProductResult> products) {

  public static SalesResult of(List<Sale> sales) {
    Accumulator totals = new Accumulator();
    sales.forEach(totals::add);
    return totals.result();
  }

  private static final class Accumulator {

    private final Map<String, ProductTotals> products = new HashMap<>();
    private int salesCount;
    private BigDecimal grossSales = BigDecimal.ZERO;
    private BigDecimal promotions = BigDecimal.ZERO;
    private BigDecimal discounts = BigDecimal.ZERO;
    private BigDecimal surcharges = BigDecimal.ZERO;
    private BigDecimal returns = BigDecimal.ZERO;
    private BigDecimal costOfGoods = BigDecimal.ZERO;
    private BigDecimal returnLosses = BigDecimal.ZERO;
    private BigDecimal openCredit = BigDecimal.ZERO;

    private void add(Sale sale) {
      salesCount++;
      if (sale.getItems() != null) {
        sale.getItems().forEach(item -> addItem(item, sale.getTimestamp()));
      }
      discounts = discounts.add(Money.of(sale.getDiscount()));
      surcharges = surcharges.add(Money.of(sale.getSurcharge()));
      sale.getReturns().forEach(this::addReturn);
      openCredit = openCredit.add(openCreditOf(sale));
    }

    private void addItem(SaleItem item, LocalDateTime soldAt) {
      BigDecimal charged = Money.of(item.getSubtotal());
      BigDecimal regular =
          Money.of(Money.multiply(item.getRegularPrice(), item.getQuantity())).max(charged);
      BigDecimal reduction = regular.subtract(charged);
      grossSales = grossSales.add(regular);
      if (item.getPromotionId() == null && item.getPromotionName() == null) {
        discounts = discounts.add(reduction);
      } else {
        promotions = promotions.add(reduction).add(Money.of(item.getPromotionDiscount()));
      }
      costOfGoods = costOfGoods.add(Money.of(item.cost()));
      totalsOf(item).sell(item, soldAt);
    }

    private void addReturn(SaleReturn saleReturn) {
      returns = returns.add(Money.of(saleReturn.getRefundAmount()));
      for (SaleItem item : saleReturn.getItems()) {
        BigDecimal cost = Money.of(item.cost());
        costOfGoods = costOfGoods.subtract(cost);
        if (!saleReturn.isRestocked()) {
          returnLosses = returnLosses.add(cost);
        }
        totalsOf(item).giveBack(item, saleReturn.isRestocked());
      }
    }

    private ProductTotals totalsOf(SaleItem item) {
      return products.computeIfAbsent(item.getProductId(), ProductTotals::new);
    }

    private static BigDecimal openCreditOf(Sale sale) {
      if (!sale.hasOpenCrediario()) {
        return BigDecimal.ZERO;
      }
      return sale.getPayments().stream()
          .filter(payment -> payment.getMethod() == PaymentMethod.CREDIARIO)
          .map(payment -> Money.of(payment.getAmount()))
          .reduce(BigDecimal.ZERO, BigDecimal::add)
          .subtract(Money.of(sale.getReturnedAmount()))
          .max(BigDecimal.ZERO);
    }

    private SalesResult result() {
      BigDecimal netRevenue =
          grossSales.subtract(promotions).subtract(discounts).add(surcharges).subtract(returns);
      BigDecimal grossProfit = netRevenue.subtract(costOfGoods).subtract(returnLosses);
      BigDecimal withoutCost =
          products.values().stream()
              .map(totals -> totals.revenueWithoutCost)
              .reduce(BigDecimal.ZERO, BigDecimal::add);
      return new SalesResult(
          new IncomeStatement(
              salesCount,
              grossSales.doubleValue(),
              promotions.doubleValue(),
              discounts.doubleValue(),
              surcharges.doubleValue(),
              returns.doubleValue(),
              netRevenue.doubleValue(),
              costOfGoods.doubleValue(),
              returnLosses.doubleValue(),
              grossProfit.doubleValue(),
              openCredit.doubleValue(),
              withoutCost.doubleValue()),
          AbcCurve.classify(
              products.values().stream()
                  .filter(totals -> totals.quantity.signum() > 0)
                  .map(ProductTotals::toResult)
                  .toList()));
    }
  }

  private static final class ProductTotals {

    private final String productId;
    private String description;
    private ProductUnit unit;
    private LocalDateTime describedAt;
    private BigDecimal quantity = Quantity.ZERO;
    private BigDecimal revenue = BigDecimal.ZERO;
    private BigDecimal cost = BigDecimal.ZERO;
    private BigDecimal revenueWithoutCost = BigDecimal.ZERO;

    private ProductTotals(String productId) {
      this.productId = productId;
    }

    private void sell(SaleItem item, LocalDateTime soldAt) {
      quantity = quantity.add(Quantity.orZero(item.getQuantity()));
      addRevenue(item, Money.of(item.netSubtotal()));
      cost = cost.add(Money.of(item.cost()));
      if (description == null || isMoreRecent(soldAt)) {
        description = item.getProductDescription();
        unit = item.getUnit();
        describedAt = soldAt;
      }
    }

    private void giveBack(SaleItem item, boolean restocked) {
      quantity = quantity.subtract(Quantity.orZero(item.getQuantity()));
      addRevenue(item, Money.of(item.netSubtotal()).negate());
      if (restocked) {
        cost = cost.subtract(Money.of(item.cost()));
      }
    }

    private void addRevenue(SaleItem item, BigDecimal amount) {
      revenue = revenue.add(amount);
      if (Money.compare(item.getCostPrice(), 0) <= 0) {
        revenueWithoutCost = revenueWithoutCost.add(amount);
      }
    }

    private boolean isMoreRecent(LocalDateTime soldAt) {
      return soldAt != null && (describedAt == null || soldAt.isAfter(describedAt));
    }

    private ProductResult toResult() {
      return new ProductResult(
          productId,
          description,
          ProductUnit.orDefault(unit),
          quantity,
          revenue.doubleValue(),
          cost.doubleValue(),
          revenue.subtract(cost).doubleValue(),
          revenueWithoutCost.signum() > 0,
          null,
          null);
    }
  }
}
