package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.SubscriptionStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

public class Subscription {

  private String id;
  private String tenantId;
  private String asaasSubscriptionId;
  private String asaasCustomerId;
  private String planTier;
  private String billingType;
  private BillingCycle cycle;
  private SubscriptionStatus status;
  private LocalDate currentPeriodStart;
  private LocalDate currentPeriodEnd;
  private LocalDate nextBillingDate;
  private LocalDate lastPaymentDate;
  private int failedPaymentCount;
  private LocalDate cancelledAt;
  private LocalDateTime createdAt;
  private LocalDateTime updatedAt;

  public Subscription() {}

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

  public String getAsaasSubscriptionId() {
    return asaasSubscriptionId;
  }

  public void setAsaasSubscriptionId(String asaasSubscriptionId) {
    this.asaasSubscriptionId = asaasSubscriptionId;
  }

  public String getAsaasCustomerId() {
    return asaasCustomerId;
  }

  public void setAsaasCustomerId(String asaasCustomerId) {
    this.asaasCustomerId = asaasCustomerId;
  }

  public String getPlanTier() {
    return planTier;
  }

  public void setPlanTier(String planTier) {
    this.planTier = planTier;
  }

  public String getBillingType() {
    return billingType;
  }

  public void setBillingType(String billingType) {
    this.billingType = billingType;
  }

  public BillingCycle getCycle() {
    return BillingCycle.orMonthly(cycle);
  }

  public void setCycle(BillingCycle cycle) {
    this.cycle = cycle;
  }

  public SubscriptionStatus getStatus() {
    return status;
  }

  public void setStatus(SubscriptionStatus status) {
    this.status = status;
  }

  public LocalDate getCurrentPeriodStart() {
    return currentPeriodStart;
  }

  public void setCurrentPeriodStart(LocalDate currentPeriodStart) {
    this.currentPeriodStart = currentPeriodStart;
  }

  public LocalDate getCurrentPeriodEnd() {
    return currentPeriodEnd;
  }

  public void setCurrentPeriodEnd(LocalDate currentPeriodEnd) {
    this.currentPeriodEnd = currentPeriodEnd;
  }

  public LocalDate getNextBillingDate() {
    return nextBillingDate;
  }

  public void setNextBillingDate(LocalDate nextBillingDate) {
    this.nextBillingDate = nextBillingDate;
  }

  public LocalDate getLastPaymentDate() {
    return lastPaymentDate;
  }

  public void setLastPaymentDate(LocalDate lastPaymentDate) {
    this.lastPaymentDate = lastPaymentDate;
  }

  public int getFailedPaymentCount() {
    return failedPaymentCount;
  }

  public void setFailedPaymentCount(int failedPaymentCount) {
    this.failedPaymentCount = failedPaymentCount;
  }

  public LocalDate getCancelledAt() {
    return cancelledAt;
  }

  public void setCancelledAt(LocalDate cancelledAt) {
    this.cancelledAt = cancelledAt;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(LocalDateTime createdAt) {
    this.createdAt = createdAt;
  }

  public LocalDateTime getUpdatedAt() {
    return updatedAt;
  }

  public void setUpdatedAt(LocalDateTime updatedAt) {
    this.updatedAt = updatedAt;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    Subscription that = (Subscription) o;
    return Objects.equals(id, that.id);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id);
  }
}
