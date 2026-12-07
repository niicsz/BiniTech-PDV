package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.util.List;

public interface TenantUseCasePort {

  Tenant createTenant(
      String name, String slug, String planId, String billingEmail, TermsAcceptance terms);

  List<User> getUsersByTenant(String tenantId);

  Tenant getTenantById(String id);

  Tenant getTenantBySlug(String slug);

  List<Tenant> getAllTenants();

  List<Tenant> getTenantsByStatus(TenantStatus status);

  Tenant approveTenant(String tenantId);

  Tenant rejectTenant(String tenantId, String reason);

  record TermsAcceptance(String version, String ip) {}

  record SelfSignup(
      String name,
      String slug,
      String planId,
      String email,
      String password,
      String phone,
      TermsAcceptance terms,
      AdTracking tracking,
      BillingCycle billingCycle) {}

  record AdTracking(String eventId, String fbp, String fbc, String userAgent, String sourceUrl) {}

  record SignupResult(Tenant tenant, boolean active, String username) {}

  SignupResult signUp(SelfSignup signup);

  Tenant blockTenant(String tenantId, String reason);

  Tenant updateTenantStatus(String tenantId, TenantStatus newStatus);
}
