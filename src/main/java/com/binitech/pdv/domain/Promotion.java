package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.ProductUnit;
import com.binitech.pdv.utils.enums.PromotionKind;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class Promotion {

  public static final int MAX_PRODUCTS = 300;
  public static final int MAX_NAME_LENGTH = 60;
  public static final int MIN_PERCENT = 1;
  public static final int MAX_PERCENT = 90;
  public static final int MAX_BUY_QUANTITY = 100;
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final double MIN_UNIT_PRICE = 0.01;

  private String id;
  private String tenantId;
  private String name;
  private PromotionKind kind;
  private List<String> productIds = new ArrayList<>();
  private double price;
  private int percent;
  private int buyQuantity;
  private int payQuantity;
  private Instant startsAt;
  private Instant endsAt;
  private Set<DayOfWeek> weekdays = EnumSet.noneOf(DayOfWeek.class);
  private boolean active;
  private Instant createdAt;
  private Instant updatedAt;

  public record Price(double unitPrice, double promotionDiscount, double saving) {}

  public void validate() {
    if (name == null || name.isBlank()) {
      throw new BusinessException("Dê um nome para a promoção.");
    }
    if (name.length() > MAX_NAME_LENGTH) {
      throw new BusinessException(
          "O nome da promoção pode ter no máximo " + MAX_NAME_LENGTH + " caracteres.");
    }
    if (kind == null) {
      throw new BusinessException("Escolha o tipo da promoção.");
    }
    if (productIds == null || productIds.isEmpty()) {
      throw new BusinessException("Escolha ao menos um produto para a promoção.");
    }
    if (productIds.size() > MAX_PRODUCTS) {
      throw new BusinessException("A promoção pode ter no máximo " + MAX_PRODUCTS + " produtos.");
    }
    validateRule();
    if (startsAt == null) {
      throw new BusinessException("Informe quando a promoção começa.");
    }
    if (endsAt != null && !endsAt.isAfter(startsAt)) {
      throw new BusinessException("O fim da promoção precisa ser depois do início.");
    }
  }

  private void validateRule() {
    switch (kind) {
      case FIXED_PRICE -> validateFixedPrice();
      case PERCENT_OFF -> validatePercent();
      case BUY_X_PAY_Y -> validateBuyAndPay();
    }
  }

  private void validateFixedPrice() {
    if (productIds.size() != 1) {
      throw new BusinessException(
          "O preço promocional vale para um produto só. Para vários produtos, use desconto em porcentagem.");
    }
    if (Money.compare(price, MIN_UNIT_PRICE) < 0) {
      throw new BusinessException("Informe o preço promocional.");
    }
  }

  private void validatePercent() {
    if (percent < MIN_PERCENT || percent > MAX_PERCENT) {
      throw new BusinessException(
          "O desconto precisa ficar entre " + MIN_PERCENT + "% e " + MAX_PERCENT + "%.");
    }
  }

  private void validateBuyAndPay() {
    if (buyQuantity < 2 || buyQuantity > MAX_BUY_QUANTITY) {
      throw new BusinessException(
          "Informe quantas unidades o cliente leva, de 2 a " + MAX_BUY_QUANTITY + ".");
    }
    if (payQuantity < 1 || payQuantity >= buyQuantity) {
      throw new BusinessException("O cliente precisa pagar menos unidades do que leva.");
    }
  }

  public boolean runsAt(Instant at, ZoneId zone) {
    if (!active || startsAt == null || at.isBefore(startsAt)) {
      return false;
    }
    if (endsAt != null && !at.isBefore(endsAt)) {
      return false;
    }
    return weekdays == null
        || weekdays.isEmpty()
        || weekdays.contains(at.atZone(zone).getDayOfWeek());
  }

  public boolean covers(String productId) {
    return productIds != null && productIds.contains(productId);
  }

  public Optional<Price> priceFor(double regularPrice, BigDecimal quantity, ProductUnit unit) {
    if (Money.compare(regularPrice, MIN_UNIT_PRICE) < 0
        || quantity == null
        || quantity.signum() <= 0) {
      return Optional.empty();
    }
    return switch (kind) {
      case FIXED_PRICE -> withUnitPrice(Money.round(price), regularPrice, quantity);
      case PERCENT_OFF -> withUnitPrice(percentPrice(regularPrice), regularPrice, quantity);
      case BUY_X_PAY_Y -> buyAndPay(regularPrice, quantity, unit);
    };
  }

  private double percentPrice(double regularPrice) {
    BigDecimal cents =
        Money.of(regularPrice)
            .movePointRight(2)
            .multiply(BigDecimal.valueOf(100L - percent))
            .divide(HUNDRED, 0, RoundingMode.HALF_UP);
    return Math.max(MIN_UNIT_PRICE, cents.movePointLeft(2).doubleValue());
  }

  private Optional<Price> buyAndPay(double regularPrice, BigDecimal quantity, ProductUnit unit) {
    if (ProductUnit.orDefault(unit).fractional()) {
      return Optional.empty();
    }
    int units = quantity.setScale(0, RoundingMode.DOWN).intValue();
    int free = (units / buyQuantity) * (buyQuantity - payQuantity);
    if (free <= 0) {
      return Optional.empty();
    }
    double discount = Money.multiply(regularPrice, free);
    return Optional.of(new Price(Money.round(regularPrice), discount, discount));
  }

  private static Optional<Price> withUnitPrice(
      double unitPrice, double regularPrice, BigDecimal quantity) {
    if (Money.compare(unitPrice, regularPrice) >= 0) {
      return Optional.empty();
    }
    double saving =
        Money.of(Money.multiply(regularPrice, quantity))
            .subtract(Money.of(Money.multiply(unitPrice, quantity)))
            .doubleValue();
    if (saving <= 0) {
      return Optional.empty();
    }
    return Optional.of(new Price(unitPrice, 0, saving));
  }

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public String getTenantId() {
    return tenantId;
  }

  public void setTenantId(String tenantId) {
    this.tenantId = tenantId;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name == null ? null : name.trim();
  }

  public PromotionKind getKind() {
    return kind;
  }

  public void setKind(PromotionKind kind) {
    this.kind = kind;
  }

  public List<String> getProductIds() {
    return productIds;
  }

  public void setProductIds(List<String> productIds) {
    this.productIds =
        productIds == null ? new ArrayList<>() : new ArrayList<>(new LinkedHashSet<>(productIds));
  }

  public double getPrice() {
    return price;
  }

  public void setPrice(double price) {
    this.price = price;
  }

  public int getPercent() {
    return percent;
  }

  public void setPercent(int percent) {
    this.percent = percent;
  }

  public int getBuyQuantity() {
    return buyQuantity;
  }

  public void setBuyQuantity(int buyQuantity) {
    this.buyQuantity = buyQuantity;
  }

  public int getPayQuantity() {
    return payQuantity;
  }

  public void setPayQuantity(int payQuantity) {
    this.payQuantity = payQuantity;
  }

  public Instant getStartsAt() {
    return startsAt;
  }

  public void setStartsAt(Instant startsAt) {
    this.startsAt = startsAt;
  }

  public Instant getEndsAt() {
    return endsAt;
  }

  public void setEndsAt(Instant endsAt) {
    this.endsAt = endsAt;
  }

  public Set<DayOfWeek> getWeekdays() {
    return weekdays;
  }

  public void setWeekdays(Set<DayOfWeek> weekdays) {
    this.weekdays =
        weekdays == null || weekdays.isEmpty()
            ? EnumSet.noneOf(DayOfWeek.class)
            : EnumSet.copyOf(weekdays);
  }

  public boolean isActive() {
    return active;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(Instant createdAt) {
    this.createdAt = createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public void setUpdatedAt(Instant updatedAt) {
    this.updatedAt = updatedAt;
  }
}
