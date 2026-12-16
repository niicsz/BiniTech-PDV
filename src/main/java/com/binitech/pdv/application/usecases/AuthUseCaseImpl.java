package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.AuthUseCasePort;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.PlanCatalog;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

public class AuthUseCaseImpl implements AuthUseCasePort {
  private final UserRepositoryPort userRepository;
  private final TenantRepositoryPort tenantRepository;
  private final AuthenticationGateway authentication;

  public AuthUseCaseImpl(
      UserRepositoryPort userRepository,
      TenantRepositoryPort tenantRepository,
      AuthenticationGateway authentication) {
    this.userRepository = userRepository;
    this.tenantRepository = tenantRepository;
    this.authentication = authentication;
  }

  @Override
  public LoginOutcome login(String username, String password, String tenantId) {
    return switch (authentication.login(username, password, tenantId)) {
      case AuthResult result -> authorizeMembership(result);
      case TwoFactorChallenge challenge -> challenge;
    };
  }

  @Override
  public AuthResult completeTwoFactorLogin(String challengeToken, String code) {
    return authorizeMembership(authentication.completeTwoFactorLogin(challengeToken, code));
  }

  @Override
  public TwoFactorStatus twoFactorStatus(String accessToken) {
    return authentication.twoFactorStatus(accessToken);
  }

  @Override
  public TwoFactorSetup setupTwoFactor(String accessToken) {
    return authentication.setupTwoFactor(accessToken);
  }

  @Override
  public List<String> enableTwoFactor(String accessToken, String code) {
    return authentication.enableTwoFactor(accessToken, code);
  }

  @Override
  public List<String> regenerateRecoveryCodes(String accessToken, String code) {
    return authentication.regenerateRecoveryCodes(accessToken, code);
  }

  @Override
  public void disableTwoFactor(String accessToken, String code) {
    authentication.disableTwoFactor(accessToken, code);
  }

  @Override
  public AuthResult refreshToken(String refreshToken) {
    return authorizeMembership(authentication.refresh(refreshToken));
  }

  @Override
  public void logout(String accessToken) {
    authentication.logout(accessToken);
  }

  @Override
  public AuthResult register(String username, String password, Role role, String tenantId) {
    String resolvedTenantId = tenantId == null || tenantId.isBlank() ? null : tenantId;
    if (role != Role.SUPER_ADMIN && resolvedTenantId == null) {
      throw new BusinessException("tenantId é obrigatório para usuários do tenant.");
    }
    boolean userExists =
        resolvedTenantId != null
            ? userRepository.existsByUsernameAndTenantId(username, resolvedTenantId)
            : userRepository.existsByUsername(username);
    if (userExists) {
      throw new BusinessException("Usuário já existe com o username: " + username);
    }
    validateOperatorLimit(role, resolvedTenantId);
    if (resolvedTenantId != null) {
      tenantRepository
          .findById(resolvedTenantId)
          .ifPresent(
              tenant ->
                  StoreNetworkUsers.requireAvailable(
                      tenantRepository, userRepository, tenant, username));
    }

    User user = new User();
    user.setUsername(username);

    user.setRole(role);
    user.setTenantId(resolvedTenantId);
    user.setActive(true);
    LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
    user.setCreatedAt(now);
    user.setUpdatedAt(now);
    User saved =
        new IdentityProvisioningUseCase(userRepository, authentication).provision(user, password);
    if (login(saved.getUsername(), password, saved.getTenantId()) instanceof AuthResult result) {
      return result;
    }
    throw new BusinessException("Não foi possível iniciar a sessão do novo usuário.");
  }

  @Override
  public void changePassword(String userId, String currentPassword, String newPassword) {
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new BusinessException("Usuário não encontrado."));
    if (user.getRole() == Role.SUPER_ADMIN) {
      throw new BusinessException(
          "A senha do super admin é gerenciada pela configuração do sistema.");
    }
    authentication.changePassword(userId, currentPassword, newPassword);
  }

  private AuthResult authorizeMembership(AuthResult result) {
    var identity = authentication.session(result.accessToken());
    User membership =
        userRepository
            .findById(identity.userId())
            .orElseThrow(() -> new BusinessException("Usuário sem acesso ao PDV."));
    if (!membership.isActive()
        || !java.util.Objects.equals(identity.tenantId(), membership.getTenantId())) {
      authentication.logout(result.accessToken());
      throw new BusinessException("Usuário sem acesso ao PDV.");
    }
    return new AuthResult(
        result.accessToken(),
        result.refreshToken(),
        membership.getUsername(),
        membership.getRole().name(),
        membership.getTenantId());
  }

  private void validateOperatorLimit(Role role, String tenantId) {
    if (role != Role.OPERATOR) {
      return;
    }
    Tenant tenant =
        tenantRepository
            .findById(tenantId)
            .orElseThrow(() -> new ResourceNotFoundException("Tenant", "id", tenantId));
    if (tenant.getStatus() != TenantStatus.ACTIVE) {
      throw new BusinessException("Somente tenants ativos podem cadastrar operadores.");
    }
    int allowed;
    try {
      allowed = PlanCatalog.operatorLimit(tenant.getPlanId(), tenant.getExtraUsers());
    } catch (IllegalArgumentException exception) {
      throw new BusinessException("O tenant não possui um plano válido.");
    }
    long currentOperators = userRepository.countByTenantIdAndRole(tenantId, Role.OPERATOR);
    if (currentOperators >= allowed) {
      throw new BusinessException(
          "Você já usa os "
              + allowed
              + " operador(es) do seu plano. Em Assinatura, contrate um usuário adicional por R$ "
              + PlanCatalog.EXCESS_PER_OPERATOR.toPlainString().replace('.', ',')
              + "/mês ou mude de plano.");
    }
  }
}
