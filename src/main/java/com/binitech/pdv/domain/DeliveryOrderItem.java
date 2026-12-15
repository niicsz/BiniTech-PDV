package com.binitech.pdv.domain;

public record DeliveryOrderItem(
    String productId,
    String description,
    double unitPrice,
    int quantity,
    String notes,
    double promotionDiscount,
    String promotionId,
    String promotionName) {

  public DeliveryOrderItem(
      String productId, String description, double unitPrice, int quantity, String notes) {
    this(productId, description, unitPrice, quantity, notes, 0, null, null);
  }

  public double grossSubtotal() {
    return Money.multiply(unitPrice, quantity);
  }

  public double subtotal() {
    return Money.of(grossSubtotal()).subtract(Money.of(promotionDiscount)).doubleValue();
  }
}
