package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.ProductUnit;
import java.math.BigDecimal;
import java.util.Objects;

public class SaleItem {

  private String productId;
  private String productDescription;
  private BigDecimal quantity;
  private ProductUnit unit;
  private double unitPrice;
  private double costPrice;
  private double subtotal;
  private double discount;
  private double surcharge;
  private double regularPrice;
  private double promotionDiscount;
  private String promotionId;
  private String promotionName;

  public SaleItem() {}

  public SaleItem(
      String productId,
      String productDescription,
      int quantity,
      double unitPrice,
      double costPrice) {
    this(productId, productDescription, Quantity.of(quantity), unitPrice, costPrice);
  }

  public SaleItem(
      String productId,
      String productDescription,
      BigDecimal quantity,
      double unitPrice,
      double costPrice) {
    this.productId = productId;
    this.productDescription = productDescription;
    this.quantity = Quantity.orZero(quantity);
    this.unitPrice = unitPrice;
    this.costPrice = costPrice;
    this.subtotal = Money.multiply(unitPrice, this.quantity);
  }

  public void recalculateSubtotal() {
    this.subtotal = Money.multiply(this.unitPrice, this.quantity);
  }

  public double priceAfterPromotion() {
    return Money.of(subtotal).subtract(Money.of(promotionDiscount)).doubleValue();
  }

  public double totalDiscount() {
    return Money.of(discount).add(Money.of(promotionDiscount)).doubleValue();
  }

  public double netSubtotal() {
    return Money.of(priceAfterPromotion())
        .subtract(Money.of(discount))
        .add(Money.of(surcharge))
        .doubleValue();
  }

  public void applyPromotion(
      double regularPrice,
      double unitPrice,
      double promotionDiscount,
      String promotionId,
      String promotionName) {
    this.regularPrice = Money.round(regularPrice);
    this.unitPrice = Money.round(unitPrice);
    this.promotionDiscount = Money.round(promotionDiscount);
    this.promotionId = promotionId;
    this.promotionName = promotionName;
    recalculateSubtotal();
  }

  public void clearPromotion(double regularPrice) {
    applyPromotion(regularPrice, unitPrice, 0, null, null);
  }

  public double getRegularPrice() {
    return regularPrice;
  }

  public void setRegularPrice(double regularPrice) {
    this.regularPrice = regularPrice;
  }

  public double getPromotionDiscount() {
    return promotionDiscount;
  }

  public void setPromotionDiscount(double promotionDiscount) {
    this.promotionDiscount = promotionDiscount;
  }

  public String getPromotionId() {
    return promotionId;
  }

  public void setPromotionId(String promotionId) {
    this.promotionId = promotionId;
  }

  public String getPromotionName() {
    return promotionName;
  }

  public void setPromotionName(String promotionName) {
    this.promotionName = promotionName;
  }

  public String getProductId() {
    return productId;
  }

  public void setProductId(String productId) {
    this.productId = productId;
  }

  public String getProductDescription() {
    return productDescription;
  }

  public void setProductDescription(String productDescription) {
    this.productDescription = productDescription;
  }

  public BigDecimal getQuantity() {
    return quantity;
  }

  public void setQuantity(BigDecimal quantity) {
    this.quantity = quantity;
  }

  public ProductUnit getUnit() {
    return ProductUnit.orDefault(unit);
  }

  public void setUnit(ProductUnit unit) {
    this.unit = unit;
  }

  public double cost() {
    return Money.multiply(costPrice, quantity);
  }

  public double getUnitPrice() {
    return unitPrice;
  }

  public void setUnitPrice(double unitPrice) {
    this.unitPrice = unitPrice;
  }

  public double getCostPrice() {
    return costPrice;
  }

  public void setCostPrice(double costPrice) {
    this.costPrice = costPrice;
  }

  public double getSubtotal() {
    return subtotal;
  }

  public void setSubtotal(double subtotal) {
    this.subtotal = subtotal;
  }

  public double getDiscount() {
    return discount;
  }

  public void setDiscount(double discount) {
    this.discount = discount;
  }

  public double getSurcharge() {
    return surcharge;
  }

  public void setSurcharge(double surcharge) {
    this.surcharge = surcharge;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    SaleItem saleItem = (SaleItem) o;
    return Objects.equals(productId, saleItem.productId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(productId);
  }

  @Override
  public String toString() {
    return "SaleItem{"
        + "productId='"
        + productId
        + '\''
        + ", productDescription='"
        + productDescription
        + '\''
        + ", quantity="
        + quantity
        + ", unitPrice="
        + unitPrice
        + ", costPrice="
        + costPrice
        + ", subtotal="
        + subtotal
        + '}';
  }
}
