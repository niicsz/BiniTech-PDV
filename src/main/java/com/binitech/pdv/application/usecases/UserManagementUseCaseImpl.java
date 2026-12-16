package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.UserManagementUseCasePort;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.PlanCatalog;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class UserManagementUseCaseImpl implements UserManagementUseCasePort {

  private static final Logger log = LoggerFactory.getLogger(UserManagementUseCaseImpl.class);

  private final UserRepositoryPort userRepository;
  private final TenantRepositoryPort tenantRepository;
  private final AuthenticationGateway authentication;

  public UserManagementUseCaseImpl(
      UserRepositoryPort userRepository,
      TenantRepositoryPort tenantRepository,
      AuthenticationGateway authentication) {
    this.userRepository = userRepository;
    this.tenantRepository = tenantRepository;
    this.authentication = authentication;
  }

  @Override
  public List<User> listUsers(String tenantId, Role actorRole) {
    requireTenantManager(tenantId, actorRole);
    return userRepository.findAllByTenantId(tenantId).stream()
        .sorted(
            Comparator.comparing(
                user -> displayName(user).toLowerCase(Locale.ROOT), Comparator.naturalOrder()))
        .toList();
  }

  @Override
  public User getUser(String userId, String tenantId, Role actorRole) {
    requireTenantManager(tenantId, actorRole);
    return findScopedUser(userId, tenantId);
  }

  @Override
  public User createUser(
      String name, String email, String password, Role role, String tenantId, Role actorRole) {
    requireTenantManager(tenantId, actorRole);
    requireAssignableRole(actorRole, role);

    Tenant tenant = getActiveTenant(tenantId);
    String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
    if (userRepository.existsByUsernameAndTenantId(normalizedEmail, tenantId)) {
      throw new BusinessException("Já existe um usuário com este e-mail na empresa.");
    }
    StoreNetworkUsers.requireAvailable(tenantRepository, userRepository, tenant, normalizedEmail);
    validateOperatorLimit(role, tenant);

    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
    User user = new User();
    user.setName(name.trim());
    user.setEmail(normalizedEmail);
    user.setUsername(normalizedEmail);

    user.setRole(role);
    user.setTenantId(tenantId);
    user.setActive(true);
    user.setCreatedAt(now);
    user.setUpdatedAt(now);

    User saved =
        new IdentityProvisioningUseCase(userRepository, authentication).provision(user, password);
    if (log.isInfoEnabled()) {
      log.info(
          "Usuário criado pelo gerenciamento: userId={} role={} tenantId={}",
          LogSanitizer.maskId(saved.getId()),
          saved.getRole(),
          LogSanitizer.maskId(tenantId));
    }
    return saved;
  }

  @Override
  public User updateStatus(
      String userId, boolean active, String actorUserId, String tenantId, Role actorRole) {
    requireTenantManager(tenantId, actorRole);
    User target = findScopedUser(userId, tenantId);
    requireCanManageTarget(actorUserId, actorRole, target);

    if (target.isActive() == active) {
      revokeSessions(target);
      return target;
    }

    target.setActive(active);
    target.setUpdatedAt(LocalDateTime.now(ZoneId.systemDefault()));
    User saved = userRepository.save(target);
    revokeSessions(saved);
    if (log.isInfoEnabled()) {
      log.info(
          "Status de usuário alterado: userId={} active={} tenantId={}",
          LogSanitizer.maskId(saved.getId()),
          active,
          LogSanitizer.maskId(tenantId));
    }
    return saved;
  }

  @Override
  public User updateRole(
      String userId, Role role, String actorUserId, String tenantId, Role actorRole) {
    requireTenantManager(tenantId, actorRole);
    User target = findScopedUser(userId, tenantId);
    requireCanManageTarget(actorUserId, actorRole, target);
    requireAssignableRole(actorRole, role);

    if (target.getRole() == role) {
      revokeSessions(target);
      return target;
    }
    if (role == Role.OPERATOR) {
      validateOperatorLimit(role, getActiveTenant(tenantId));
    }

    Role previousRole = target.getRole();
    target.setRole(role);
    target.setUpdatedAt(LocalDateTime.now(ZoneId.systemDefault()));
    User saved = userRepository.save(target);
    revokeSessions(saved);
    if (log.isInfoEnabled()) {
      log.info(
          "Role de usuário alterada: userId={} previousRole={} newRole={} tenantId={}",
          LogSanitizer.maskId(saved.getId()),
          previousRole,
          role,
          LogSanitizer.maskId(tenantId));
    }
    return saved;
  }

  @Override
  public boolean resetTwoFactor(
      String userId, String actorUserId, String tenantId, Role actorRole) {
    requireTenantManager(tenantId, actorRole);
    User target = findScopedUser(userId, tenantId);
    requireCanManageTarget(actorUserId, actorRole, target);
    boolean reset = authentication.resetTwoFactor(target.getId());
    if (log.isWarnEnabled()) {
      log.warn(
          "Verificação em duas etapas redefinida pelo administrador: userId={} actorUserId={}"
              + " tenantId={} reset={}",
          LogSanitizer.maskId(target.getId()),
          LogSanitizer.maskId(actorUserId),
          LogSanitizer.maskId(tenantId),
          reset);
    }
    return reset;
  }

  private void requireTenantManager(String tenantId, Role actorRole) {
    if (tenantId == null || tenantId.isBlank()) {
      throw new PermissionDeniedException("Administrador sem tenant associado.");
    }
    if (actorRole != Role.ADMIN && actorRole != Role.TENANT_ADMIN) {
      throw new PermissionDeniedException("Role sem permissão para gerenciar usuários.");
    }
  }

  private User findScopedUser(String userId, String tenantId) {
    return userRepository
        .findByIdAndTenantId(userId, tenantId)
        .orElseThrow(() -> new ResourceNotFoundException("Usuário", "id", userId));
  }

  private void requireCanManageTarget(String actorUserId, Role actorRole, User target) {
    if (target.getId().equals(actorUserId)) {
      throw new PermissionDeniedException(
          "Não é permitido administrar a própria conta por esta tela.");
    }
    boolean allowed =
        actorRole == Role.ADMIN
            ? target.getRole() == Role.TENANT_ADMIN || target.getRole() == Role.OPERATOR
            : target.getRole() == Role.OPERATOR;
    if (!allowed) {
      throw new PermissionDeniedException("Não é permitido administrar um usuário deste nível.");
    }
  }

  private void requireAssignableRole(Role actorRole, Role requestedRole) {
    boolean allowed =
        actorRole == Role.ADMIN
            ? requestedRole == Role.TENANT_ADMIN || requestedRole == Role.OPERATOR
            : requestedRole == Role.OPERATOR;
    if (!allowed) {
      throw new PermissionDeniedException("Não é permitido atribuir a role solicitada.");
    }
  }

  private Tenant getActiveTenant(String tenantId) {
    Tenant tenant =
        tenantRepository
            .findById(tenantId)
            .orElseThrow(() -> new ResourceNotFoundException("Tenant", "id", tenantId));
    if (tenant.getStatus() != TenantStatus.ACTIVE) {
      throw new BusinessException("Somente tenants ativos podem gerenciar usuários.");
    }
    return tenant;
  }

  private void validateOperatorLimit(Role role, Tenant tenant) {
    if (role != Role.OPERATOR) {
      return;
    }
    int allowed;
    try {
      allowed = PlanCatalog.operatorLimit(tenant.getPlanId(), tenant.getExtraUsers());
    } catch (IllegalArgumentException exception) {
      throw new BusinessException("O tenant não possui um plano válido.");
    }
    long currentOperators = userRepository.countByTenantIdAndRole(tenant.getId(), Role.OPERATOR);
    if (currentOperators >= allowed) {
      throw new BusinessException(
          "Você já usa os "
              + allowed
              + " operador(es) do seu plano. Em Assinatura, contrate um usuário adicional por R$ "
              + PlanCatalog.EXCESS_PER_OPERATOR.toPlainString().replace('.', ',')
              + "/mês ou mude de plano.");
    }
  }

  private void revokeSessions(User user) {
    authentication.revokeSessions(user.getId());
  }

  private String displayName(User user) {
    return user.getName() == null || user.getName().isBlank() ? user.getUsername() : user.getName();
  }
}
