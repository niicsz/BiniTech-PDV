package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.CouponKind;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

public class DeliveryCoupon {

  public static final int MAX_PERCENT = 90;
  public static final double MAX_FIXED = 100_000;
  private static final String CODE_PATTERN = "[A-Z0-9-]{3,20}";

  private String id;
  private String tenantId;
  private String code;
  private CouponKind kind;
  private double value;
  private double minimumOrder;
  private LocalDate startsOn;
  private LocalDate endsOn;
  private Integer maxUses;
  private int uses;
  private boolean active;
  private Instant createdAt;

  public static String normalizeCode(String raw) {
    String code = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
    if (!code.matches(CODE_PATTERN)) {
      throw new BusinessException(
          "O código do cupom deve ter de 3 a 20 letras, números ou hífen, sem espaço.");
    }
    return code;
  }

  public void validate() {
    if (kind == null) {
      throw new BusinessException("Escolha se o cupom dá desconto em porcentagem ou em reais.");
    }
    if (kind == CouponKind.PERCENT && (value < 1 || value > MAX_PERCENT)) {
      throw new BusinessException("O desconto em porcentagem deve ficar entre 1% e 90%.");
    }
    if (kind == CouponKind.FIXED && (value <= 0 || value > MAX_FIXED)) {
      throw new BusinessException("Informe um desconto em reais maior que zero.");
    }
    if (minimumOrder < 0) {
      throw new BusinessException("O pedido mínimo do cupom não pode ser negativo.");
    }
    if (startsOn != null && endsOn != null && endsOn.isBefore(startsOn)) {
      throw new BusinessException("A data final do cupom não pode ser antes da inicial.");
    }
    if (maxUses != null && maxUses < 1) {
      throw new BusinessException("O limite de usos deve ser de pelo menos 1.");
    }
  }

  public void ensureUsable(LocalDate today, double subtotal) {
    if (!active
        || (startsOn != null && today.isBefore(startsOn))
        || (endsOn != null && today.isAfter(endsOn))) {
      throw new BusinessException("Este cupom não está valendo.");
    }
    if (maxUses != null && uses >= maxUses) {
      throw new BusinessException("Este cupom já foi usado o máximo de vezes.");
    }
    if (Money.compare(subtotal, minimumOrder) < 0) {
      throw new BusinessException(
          "Este cupom vale para pedidos a partir de "
              + DeliveryWhatsappMessage.money(minimumOrder)
              + " em produtos.");
    }
  }

  public double discountFor(double subtotal) {
    double discount =
        kind == CouponKind.PERCENT ? Money.round(subtotal * value / 100) : Money.round(value);
    double ceiling = Math.max(0, Money.round(subtotal - 0.01));
    return Math.clamp(discount, 0, ceiling);
  }

  public String description() {
    if (kind == CouponKind.PERCENT) {
      return Math.round(value) + "% de desconto";
    }
    return DeliveryWhatsappMessage.money(value) + " de desconto";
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

  public String getCode() {
    return code;
  }

  public void setCode(String code) {
    this.code = code;
  }

  public CouponKind getKind() {
    return kind;
  }

  public void setKind(CouponKind kind) {
    this.kind = kind;
  }

  public double getValue() {
    return value;
  }

  public void setValue(double value) {
    this.value = value;
  }

  public double getMinimumOrder() {
    return minimumOrder;
  }

  public void setMinimumOrder(double minimumOrder) {
    this.minimumOrder = minimumOrder;
  }

  public LocalDate getStartsOn() {
    return startsOn;
  }

  public void setStartsOn(LocalDate startsOn) {
    this.startsOn = startsOn;
  }

  public LocalDate getEndsOn() {
    return endsOn;
  }

  public void setEndsOn(LocalDate endsOn) {
    this.endsOn = endsOn;
  }

  public Integer getMaxUses() {
    return maxUses;
  }

  public void setMaxUses(Integer maxUses) {
    this.maxUses = maxUses;
  }

  public int getUses() {
    return uses;
  }

  public void setUses(int uses) {
    this.uses = uses;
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
}
