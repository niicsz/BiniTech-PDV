package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.TenantDocument;
import com.binitech.pdv.adapters.outbound.persistence.repository.SpringDataTenantRepository;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class TenantRepositoryAdapter implements TenantRepositoryPort {

  private final SpringDataTenantRepository repository;

  public TenantRepositoryAdapter(SpringDataTenantRepository repository) {
    this.repository = repository;
  }

  @Override
  public Tenant save(Tenant tenant) {
    return toDomain(repository.save(toDocument(tenant)));
  }

  @Override
  public Optional<Tenant> findById(String id) {
    return repository.findById(id).map(this::toDomain);
  }

  @Override
  public Optional<Tenant> findBySlug(String slug) {
    return repository.findBySlug(slug).map(this::toDomain);
  }

  @Override
  public boolean existsByBillingEmail(String billingEmail) {
    return repository.existsByBillingEmail(billingEmail);
  }

  @Override
  public List<Tenant> findNetwork(String networkKey) {
    return repository.findAllByIdOrNetworkId(networkKey, networkKey).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public boolean existsBySlug(String slug) {
    return repository.existsBySlug(slug);
  }

  @Override
  public List<Tenant> findAll() {
    return repository.findAll().stream().map(this::toDomain).toList();
  }

  @Override
  public List<Tenant> findAllByStatus(TenantStatus status) {
    return repository.findAllByStatus(status.name()).stream().map(this::toDomain).toList();
  }

  private TenantDocument toDocument(Tenant tenant) {
    return TenantDocument.builder()
        .id(tenant.getId())
        .slug(tenant.getSlug())
        .name(tenant.getName())
        .status(tenant.getStatus() != null ? tenant.getStatus().name() : null)
        .planId(tenant.getPlanId())
        .billingEmail(tenant.getBillingEmail())
        .trialEndsAt(tenant.getTrialEndsAt())
        .blockedAt(tenant.getBlockedAt())
        .blockReason(tenant.getBlockReason())
        .createdAt(tenant.getCreatedAt())
        .updatedAt(tenant.getUpdatedAt())
        .termsAcceptedAt(tenant.getTermsAcceptedAt())
        .termsVersion(tenant.getTermsVersion())
        .termsAcceptedIp(tenant.getTermsAcceptedIp())
        .dataPurgedAt(tenant.getDataPurgedAt())
        .extraUsers(tenant.getExtraUsers())
        .billingCycle(tenant.getBillingCycle().name())
        .contactPhone(tenant.getContactPhone())
        .networkId(tenant.getNetworkId())
        .trialEmailsSent(tenant.getTrialEmailsSent())
        .build();
  }

  private Tenant toDomain(TenantDocument doc) {
    Tenant tenant = new Tenant();
    tenant.setId(doc.getId());
    tenant.setName(doc.getName());
    tenant.setSlug(doc.getSlug());
    tenant.setStatus(doc.getStatus() != null ? TenantStatus.valueOf(doc.getStatus()) : null);
    tenant.setPlanId(doc.getPlanId());
    tenant.setBillingEmail(doc.getBillingEmail());
    tenant.setTrialEndsAt(doc.getTrialEndsAt());
    tenant.setBlockedAt(doc.getBlockedAt());
    tenant.setBlockReason(doc.getBlockReason());
    tenant.setCreatedAt(doc.getCreatedAt());
    tenant.setUpdatedAt(doc.getUpdatedAt());
    tenant.setTermsAcceptedAt(doc.getTermsAcceptedAt());
    tenant.setTermsVersion(doc.getTermsVersion());
    tenant.setTermsAcceptedIp(doc.getTermsAcceptedIp());
    tenant.setDataPurgedAt(doc.getDataPurgedAt());
    tenant.setExtraUsers(doc.getExtraUsers());
    tenant.setBillingCycle(BillingCycle.fromStored(doc.getBillingCycle()));
    tenant.setContactPhone(doc.getContactPhone());
    tenant.setNetworkId(doc.getNetworkId());
    tenant.setTrialEmailsSent(doc.getTrialEmailsSent());
    return tenant;
  }
}
