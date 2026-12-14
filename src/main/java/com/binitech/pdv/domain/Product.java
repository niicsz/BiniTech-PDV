package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.ProductUnit;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

public class Product implements Serializable {

  private static final long serialVersionUID = 1L;

  private String id;
  private String barcode;
  private String description;
  private double price;
  private double costPrice;
  private BigDecimal stockQuantity = Quantity.ZERO;
  private ProductUnit unit = ProductUnit.UN;
  private boolean active;
  private String userId;
  private String tenantId;
  private String category;
  private String ncm;
  private String cfop;
  private String csosn;
  private String classTrib;
  private String simplesActivity;
  private boolean deliveryVisible;
  private Boolean preorder;
  private String imageKey;

  public Product() {
    this.active = true;
  }

  public void decreaseStock(BigDecimal quantity) {
    if (quantity.compareTo(getStockQuantity()) > 0) {
      throw new IllegalArgumentException(
          "Estoque insuficiente para o produto: " + this.description);
    }
    this.stockQuantity = getStockQuantity().subtract(quantity);
  }

  public void increaseStock(BigDecimal quantity) {
    this.stockQuantity = getStockQuantity().add(quantity);
  }

  public ProductUnit getUnit() {
    return ProductUnit.orDefault(unit);
  }

  public void setUnit(ProductUnit unit) {
    this.unit = unit;
  }

  public boolean hasUnit() {
    return unit != null;
  }

  public boolean isDeliveryVisible() {
    return deliveryVisible;
  }

  public void setDeliveryVisible(boolean deliveryVisible) {
    this.deliveryVisible = deliveryVisible;
  }

  public Boolean getPreorder() {
    return preorder;
  }

  public void setPreorder(Boolean preorder) {
    this.preorder = preorder;
  }

  public void changePreorder(Boolean requested) {
    if (requested != null) {
      this.preorder = requested;
    }
  }

  public boolean acceptsPreorder() {
    return Boolean.TRUE.equals(preorder);
  }

  public String getNcm() {
    return ncm;
  }

  public void setNcm(String ncm) {
    this.ncm = ncm;
  }

  public String getCfop() {
    return cfop;
  }

  public void setCfop(String cfop) {
    this.cfop = cfop;
  }

  public String getCsosn() {
    return csosn;
  }

  public void setCsosn(String csosn) {
    this.csosn = csosn;
  }

  public String getClassTrib() {
    return classTrib;
  }

  public void setClassTrib(String classTrib) {
    this.classTrib = classTrib;
  }

  public String getSimplesActivity() {
    return simplesActivity;
  }

  public void setSimplesActivity(String simplesActivity) {
    this.simplesActivity = simplesActivity;
  }

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public String getBarcode() {
    return barcode;
  }

  public void setBarcode(String barcode) {
    this.barcode = barcode;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public double getPrice() {
    return price;
  }

  public void setPrice(double price) {
    this.price = price;
  }

  public double getCostPrice() {
    return costPrice;
  }

  public void setCostPrice(double costPrice) {
    this.costPrice = costPrice;
  }

  public BigDecimal getStockQuantity() {
    return Quantity.orZero(stockQuantity);
  }

  public void setStockQuantity(BigDecimal stockQuantity) {
    this.stockQuantity = stockQuantity;
  }

  public boolean isActive() {
    return active;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public String getUserId() {
    return userId;
  }

  public void setUserId(String userId) {
    this.userId = userId;
  }

  public String getTenantId() {
    return tenantId;
  }

  public void setTenantId(String tenantId) {
    this.tenantId = tenantId;
  }

  public String getCategory() {
    return category;
  }

  public void setCategory(String category) {
    this.category = category;
  }

  public String getImageKey() {
    return imageKey;
  }

  public void setImageKey(String imageKey) {
    this.imageKey = imageKey;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    Product product = (Product) o;
    return Objects.equals(id, product.id);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id);
  }

  @Override
  public String toString() {
    return "Product{"
        + "id='"
        + id
        + '\''
        + ", barcode='"
        + barcode
        + '\''
        + ", description='"
        + description
        + '\''
        + ", price="
        + price
        + ", costPrice="
        + costPrice
        + ", stockQuantity="
        + stockQuantity
        + ", active="
        + active
        + ", category='"
        + category
        + '\''
        + ", tenantId='"
        + tenantId
        + '\''
        + '}';
  }
}
