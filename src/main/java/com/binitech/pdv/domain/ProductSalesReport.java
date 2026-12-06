package com.binitech.pdv.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ProductSalesReport {

  private static final Comparator<ProductSalesSummary> LARGEST_AMOUNT_FIRST =
      Comparator.comparingDouble(ProductSalesSummary::totalAmount)
          .reversed()
          .thenComparing(
              ProductSalesSummary::productDescription,
              Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

  private ProductSalesReport() {}

  public static List<ProductSalesSummary> summarize(List<Sale> sales) {
    Map<String, ProductTotals> totals = new HashMap<>();
    for (Sale sale : sales) {
      if (sale.getItems() != null) {
        for (SaleItem item : sale.getItems()) {
          totals
              .computeIfAbsent(item.getProductId(), ProductTotals::new)
              .add(item, sale.getTimestamp());
        }
      }
      for (SaleReturn saleReturn : sale.getReturns()) {
        for (SaleItem item : saleReturn.getItems()) {
          totals.computeIfAbsent(item.getProductId(), ProductTotals::new).subtract(item);
        }
      }
    }
    return totals.values().stream()
        .filter(ProductTotals::hasQuantity)
        .map(ProductTotals::toSummary)
        .sorted(LARGEST_AMOUNT_FIRST)
        .toList();
  }

  private static final class ProductTotals {

    private final String productId;
    private String description;
    private LocalDateTime describedAt;
    private int quantity;
    private BigDecimal amount = BigDecimal.ZERO;

    private ProductTotals(String productId) {
      this.productId = productId;
    }

    private void add(SaleItem item, LocalDateTime soldAt) {
      quantity += item.getQuantity();
      amount = amount.add(Money.of(item.netSubtotal()));
      if (description == null || isMoreRecent(soldAt)) {
        description = item.getProductDescription();
        describedAt = soldAt;
      }
    }

    private boolean isMoreRecent(LocalDateTime soldAt) {
      return soldAt != null && (describedAt == null || soldAt.isAfter(describedAt));
    }

    private void subtract(SaleItem item) {
      quantity -= item.getQuantity();
      amount = amount.subtract(Money.of(item.netSubtotal()));
    }

    private boolean hasQuantity() {
      return quantity > 0;
    }

    private ProductSalesSummary toSummary() {
      BigDecimal averagePrice =
          amount.divide(BigDecimal.valueOf(quantity), 2, RoundingMode.HALF_UP);
      return new ProductSalesSummary(
          productId, description, quantity, amount.doubleValue(), averagePrice.doubleValue());
    }
  }
}
