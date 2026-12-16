package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

public class Tenant {

  public static final int TRIAL_DAYS = 7;

  private String id;
  private String name;
  private String slug;
  private TenantStatus status;
  private String planId;
  private String billingEmail;
  private LocalDate trialEndsAt;
  private LocalDate blockedAt;
  private String blockReason;
  private LocalDateTime createdAt;
  private LocalDateTime updatedAt;
  private LocalDateTime termsAcceptedAt;
  private String termsVersion;
  private String termsAcceptedIp;
  private LocalDateTime dataPurgedAt;
  private int extraUsers;
  private BillingCycle billingCycle;
  private String contactPhone;
  private String networkId;
  private Set<String> trialEmailsSent = new LinkedHashSet<>();

  public Tenant() {}

  public LocalDateTime getTermsAcceptedAt() {
    return termsAcceptedAt;
  }

  public void setTermsAcceptedAt(LocalDateTime termsAcceptedAt) {
    this.termsAcceptedAt = termsAcceptedAt;
  }

  public String getTermsVersion() {
    return termsVersion;
  }

  public void setTermsVersion(String termsVersion) {
    this.termsVersion = termsVersion;
  }

  public String getTermsAcceptedIp() {
    return termsAcceptedIp;
  }

  public void setTermsAcceptedIp(String termsAcceptedIp) {
    this.termsAcceptedIp = termsAcceptedIp;
  }

  public String getNetworkId() {
    return networkId;
  }

  public void setNetworkId(String networkId) {
    this.networkId = networkId;
  }

  public String networkKey() {
    return networkId == null ? id : networkId;
  }

  public String getContactPhone() {
    return contactPhone;
  }

  public void setContactPhone(String contactPhone) {
    this.contactPhone = contactPhone;
  }

  public int getExtraUsers() {
    return extraUsers;
  }

  public BillingCycle getBillingCycle() {
    return BillingCycle.orMonthly(billingCycle);
  }

  public void setBillingCycle(BillingCycle billingCycle) {
    this.billingCycle = billingCycle;
  }

  public void setExtraUsers(int extraUsers) {
    this.extraUsers = extraUsers;
  }

  public LocalDateTime getDataPurgedAt() {
    return dataPurgedAt;
  }

  public void setDataPurgedAt(LocalDateTime dataPurgedAt) {
    this.dataPurgedAt = dataPurgedAt;
  }

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getSlug() {
    return slug;
  }

  public void setSlug(String slug) {
    this.slug = slug;
  }

  public TenantStatus getStatus() {
    return status;
  }

  public void setStatus(TenantStatus status) {
    this.status = status;
  }

  public String getPlanId() {
    return planId;
  }

  public void setPlanId(String planId) {
    this.planId = planId;
  }

  public String getBillingEmail() {
    return billingEmail;
  }

  public void setBillingEmail(String billingEmail) {
    this.billingEmail = billingEmail;
  }

  public void startTrial(LocalDate today) {
    if (trialEndsAt == null) {
      trialEndsAt = today.plusDays(TRIAL_DAYS);
    }
  }

  public Set<String> getTrialEmailsSent() {
    return trialEmailsSent;
  }

  public void setTrialEmailsSent(Set<String> trialEmailsSent) {
    this.trialEmailsSent = trialEmailsSent == null ? new LinkedHashSet<>() : trialEmailsSent;
  }

  public boolean trialExpired(LocalDate today) {
    return trialEndsAt != null && today.isAfter(trialEndsAt);
  }

  public LocalDate getTrialEndsAt() {
    return trialEndsAt;
  }

  public void setTrialEndsAt(LocalDate trialEndsAt) {
    this.trialEndsAt = trialEndsAt;
  }

  public LocalDate getBlockedAt() {
    return blockedAt;
  }

  public void setBlockedAt(LocalDate blockedAt) {
    this.blockedAt = blockedAt;
  }

  public String getBlockReason() {
    return blockReason;
  }

  public void setBlockReason(String blockReason) {
    this.blockReason = blockReason;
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
    Tenant tenant = (Tenant) o;
    return Objects.equals(id, tenant.id);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id);
  }

  @Override
  public String toString() {
    return "Tenant{"
        + "id='"
        + id
        + '\''
        + ", name='"
        + name
        + '\''
        + ", slug='"
        + slug
        + '\''
        + ", status="
        + status
        + '}';
  }
}
