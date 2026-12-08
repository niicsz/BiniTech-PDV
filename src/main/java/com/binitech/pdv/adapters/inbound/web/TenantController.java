package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.application.ports.inbound.BillingUseCasePort;
import com.binitech.pdv.application.ports.inbound.TenantUseCasePort;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.TenantStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.text.Normalizer;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
public class TenantController {

  private final TenantUseCasePort tenantUseCase;
  private final BillingUseCasePort billingUseCase;
  private final SignupRateLimiter signupLimiter;

  public TenantController(
      TenantUseCasePort tenantUseCase,
      BillingUseCasePort billingUseCase,
      SignupRateLimiter signupLimiter) {
    this.tenantUseCase = tenantUseCase;
    this.billingUseCase = billingUseCase;
    this.signupLimiter = signupLimiter;
  }

  @PostMapping("/api/public/tenants")
  public ResponseEntity<SignupReply> createTenant(
      @Valid @RequestBody CreateTenantRequest request, HttpServletRequest httpRequest) {
    String ip = ClientIpResolver.resolve(httpRequest);
    if (request.website() != null && !request.website().isBlank()) {
      throw new BusinessException("Não foi possível concluir o cadastro.");
    }
    if (!signupLimiter.tryAcquire(ip)) {
      return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
          .body(new SignupError("Muitos cadastros a partir desta rede. Tente de novo amanhã."));
    }
    if (request.password() != null) {
      TenantUseCasePort.SignupResult result =
          tenantUseCase.signUp(
              new TenantUseCasePort.SelfSignup(
                  request.name(),
                  generateSlug(request.name()),
                  request.planId(),
                  request.billingEmail(),
                  request.password(),
                  request.phone(),
                  new TenantUseCasePort.TermsAcceptance(request.termsVersion(), ip),
                  Boolean.TRUE.equals(request.adsConsent())
                      ? new TenantUseCasePort.AdTracking(
                          request.eventId(),
                          request.fbp(),
                          request.fbc(),
                          httpRequest.getHeader("User-Agent"),
                          request.sourceUrl())
                      : null,
                  billingCycleOf(request.billingCycle())));
      Tenant created = result.tenant();
      return ResponseEntity.status(HttpStatus.CREATED)
          .body(
              new SignupResponse(
                  created.getId(),
                  created.getName(),
                  created.getSlug(),
                  created.getStatus().name(),
                  created.getPlanId(),
                  result.active(),
                  result.username(),
                  created.getTrialEndsAt()));
    }
    Tenant tenant =
        tenantUseCase.createTenant(
            request.name(),
            generateSlug(request.name()),
            request.planId(),
            request.billingEmail(),
            new TenantUseCasePort.TermsAcceptance(request.termsVersion(), ip));
    return ResponseEntity.status(HttpStatus.CREATED).body(toDto(tenant));
  }

  static BillingCycle billingCycleOf(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return BillingCycle.parse(value);
    } catch (IllegalArgumentException _) {
      throw new BusinessException("Escolha a cobrança mensal ou anual.");
    }
  }

  @GetMapping("/api/public/tenants/slug/{slug}")
  public ResponseEntity<PublicTenantDTO> getTenantBySlug(@PathVariable String slug) {
    Tenant tenant = tenantUseCase.getTenantBySlug(slug);
    return ResponseEntity.ok(new PublicTenantDTO(tenant.getName(), tenant.getSlug()));
  }

  @GetMapping("/api/admin/tenants")
  public ResponseEntity<List<TenantDTO>> listTenants() {
    return ResponseEntity.ok(tenantUseCase.getAllTenants().stream().map(this::toDto).toList());
  }

  @GetMapping("/api/admin/tenants/{id}")
  public ResponseEntity<TenantDTO> getTenantById(@PathVariable String id) {
    return ResponseEntity.ok(toDto(tenantUseCase.getTenantById(id)));
  }

  @GetMapping("/api/admin/tenants/{id}/users")
  public ResponseEntity<List<TenantUserDTO>> getTenantUsers(@PathVariable String id) {
    List<TenantUserDTO> users =
        tenantUseCase.getUsersByTenant(id).stream()
            .map(
                user ->
                    new TenantUserDTO(
                        user.getId(),
                        user.getUsername(),
                        user.getRole() != null ? user.getRole().name() : null))
            .toList();
    return ResponseEntity.ok(users);
  }

  @PostMapping("/api/admin/tenants/{id}/approve")
  public ResponseEntity<TenantDTO> approveTenant(@PathVariable String id) {
    return ResponseEntity.ok(toDto(tenantUseCase.approveTenant(id)));
  }

  @PostMapping("/api/admin/tenants/{id}/reject")
  public ResponseEntity<TenantDTO> rejectTenant(
      @PathVariable String id, @Valid @RequestBody RejectTenantRequest request) {
    return ResponseEntity.ok(toDto(tenantUseCase.rejectTenant(id, request.reason())));
  }

  @PostMapping("/api/admin/tenants/{id}/block")
  public ResponseEntity<TenantDTO> blockTenant(
      @PathVariable String id, @Valid @RequestBody BlockTenantRequest request) {
    return ResponseEntity.ok(toDto(tenantUseCase.blockTenant(id, request.reason())));
  }

  @PostMapping("/api/admin/tenants/{id}/activate")
  public ResponseEntity<TenantDTO> activateTenant(
      @PathVariable String id, @Valid @RequestBody ManualActivationRequest request) {
    Tenant tenant = tenantUseCase.getTenantById(id);
    if (tenant.getStatus() == TenantStatus.PENDING_APPROVAL) {
      tenantUseCase.approveTenant(id);
    }
    billingUseCase.manuallyActivate(id, request.paymentMethod());
    return ResponseEntity.ok(toDto(tenantUseCase.getTenantById(id)));
  }

  private TenantDTO toDto(Tenant tenant) {
    return new TenantDTO(
        tenant.getId(),
        tenant.getName(),
        tenant.getSlug(),
        tenant.getStatus() != null ? tenant.getStatus().name() : null,
        tenant.getPlanId(),
        tenant.getBillingEmail(),
        tenant.getTrialEndsAt(),
        tenant.getBlockedAt(),
        tenant.getBlockReason(),
        tenant.getCreatedAt(),
        tenant.getUpdatedAt());
  }

  private String generateSlug(String name) {
    String normalized = Normalizer.normalize(name, Normalizer.Form.NFD);
    String slug =
        normalized
            .replaceAll("\\p{M}", "")
            .toLowerCase()
            .replaceAll("[^a-z0-9]++", "-")
            .replaceAll("(?:^-++)|(?:-++$)", "");
    if (slug.isBlank()) {
      throw new BusinessException("Não foi possível gerar um slug válido para o tenant.");
    }
    return slug;
  }

  public record CreateTenantRequest(
      @NotBlank @Size(min = 2, max = 120) String name,
      @NotBlank @Pattern(regexp = "starter|pro|enterprise") String planId,
      @NotBlank @Email @Size(max = 254) String billingEmail,
      @NotNull @AssertTrue Boolean acceptedTerms,
      @NotBlank @Size(max = 20) String termsVersion,
      @Size(min = 8, max = 128) String password,
      @Pattern(regexp = "^[0-9 ()+-]{10,20}$", message = "WhatsApp inválido") String phone,
      @Size(max = 200) String website,
      Boolean adsConsent,
      @Size(max = 64) String eventId,
      @Size(max = 200) String fbp,
      @Size(max = 500) String fbc,
      @Size(max = 500) String sourceUrl,
      @Pattern(regexp = "(?i)(MONTHLY|YEARLY)", message = "Escolha a cobrança mensal ou anual.")
          String billingCycle) {}

  public sealed interface SignupReply permits TenantDTO, SignupResponse, SignupError {}

  public record SignupResponse(
      String id,
      String name,
      String slug,
      String status,
      String planId,
      boolean active,
      String username,
      java.time.LocalDate trialEndsAt)
      implements SignupReply {}

  public record SignupError(String message) implements SignupReply {}

  public record BlockTenantRequest(@NotBlank @Size(max = 500) String reason) {}

  public record RejectTenantRequest(@NotBlank @Size(max = 500) String reason) {}

  public record ManualActivationRequest(@NotNull PaymentMethod paymentMethod) {}

  public record TenantUserDTO(String id, String username, String role) {}

  public record PublicTenantDTO(String name, String slug) {}

  public record TenantDTO(
      String id,
      String name,
      String slug,
      String status,
      String planId,
      String billingEmail,
      java.time.LocalDate trialEndsAt,
      java.time.LocalDate blockedAt,
      String blockReason,
      java.time.LocalDateTime createdAt,
      java.time.LocalDateTime updatedAt)
      implements SignupReply {}
}
