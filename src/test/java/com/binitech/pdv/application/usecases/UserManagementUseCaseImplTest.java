package com.binitech.pdv.application.usecases;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.binitech.pdv.application.ports.outbound.RefreshTokenRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.config.TokenBlacklistService;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserManagementUseCaseImplTest {

  @Mock private UserRepositoryPort userRepository;
  @Mock private TenantRepositoryPort tenantRepository;
  @Mock private RefreshTokenRepositoryPort refreshTokenRepository;
  @Mock private TokenBlacklistService tokenBlacklistService;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private com.binitech.pdv.application.ports.outbound.AuthenticationGateway authentication;

  private UserManagementUseCaseImpl useCase;

  @BeforeEach
  void setUp() {
    useCase = new UserManagementUseCaseImpl(userRepository, tenantRepository, authentication);
  }

  @Test
  @DisplayName("ADMIN lista somente usuários do tenant informado pelo contexto")
  void listUsers_asAdmin_shouldUseAuthenticatedTenant() {
    when(userRepository.findAllByTenantId("tenant-a"))
        .thenReturn(List.of(user("op-a", Role.OPERATOR, "tenant-a")));

    List<User> result = useCase.listUsers("tenant-a", Role.ADMIN);

    assertEquals(1, result.size());
    assertEquals("tenant-a", result.getFirst().getTenantId());
    verify(userRepository).findAllByTenantId("tenant-a");
    verify(userRepository, never()).findAllByTenantId("tenant-b");
  }

  @Test
  @DisplayName("ID de outro tenant não permite leitura cross-tenant")
  void getUser_withCrossTenantId_shouldReturnNotFound() {
    when(userRepository.findByIdAndTenantId("user-b", "tenant-a")).thenReturn(Optional.empty());

    assertThrows(
        ResourceNotFoundException.class,
        () -> useCase.getUser("user-b", "tenant-a", Role.TENANT_ADMIN));
    verify(userRepository, never()).findById("user-b");
  }

  @Test
  @DisplayName("TENANT_ADMIN desativa operador e revoga todas as sessões")
  void updateStatus_deactivateOperator_shouldRevokeSessions() {
    User operator = user("operator", Role.OPERATOR, "tenant-a");
    when(userRepository.findByIdAndTenantId(operator.getId(), "tenant-a"))
        .thenReturn(Optional.of(operator));
    when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

    User result =
        useCase.updateStatus(
            operator.getId(), false, "tenant-admin", "tenant-a", Role.TENANT_ADMIN);

    assertFalse(result.isActive());
    verify(authentication).revokeSessions(operator.getId());
    verifyNoInteractions(refreshTokenRepository, tokenBlacklistService);
  }

  @Test
  @DisplayName("TENANT_ADMIN reativa operador autorizado")
  void updateStatus_reactivateOperator_shouldPersist() {
    User operator = user("operator", Role.OPERATOR, "tenant-a");
    operator.setActive(false);
    when(userRepository.findByIdAndTenantId(operator.getId(), "tenant-a"))
        .thenReturn(Optional.of(operator));
    when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

    User result =
        useCase.updateStatus(operator.getId(), true, "tenant-admin", "tenant-a", Role.TENANT_ADMIN);

    assertTrue(result.isActive());
    verify(userRepository).save(operator);
  }

  @Test
  @DisplayName("TENANT_ADMIN redefine 2FA de operador do próprio tenant")
  void resetTwoFactor_operator_shouldCallAuth() {
    User operator = user("operator", Role.OPERATOR, "tenant-a");
    when(userRepository.findByIdAndTenantId(operator.getId(), "tenant-a"))
        .thenReturn(Optional.of(operator));
    when(authentication.resetTwoFactor(operator.getId())).thenReturn(true);

    assertTrue(
        useCase.resetTwoFactor(operator.getId(), "tenant-admin", "tenant-a", Role.TENANT_ADMIN));
    verify(authentication).resetTwoFactor(operator.getId());
  }

  @Test
  @DisplayName("Redefinir 2FA respeita hierarquia, tenant e própria conta")
  void resetTwoFactor_forbiddenTargets_shouldNotCallAuth() {
    User tenantAdmin = user("other-admin", Role.TENANT_ADMIN, "tenant-a");
    String targetId = tenantAdmin.getId();
    when(userRepository.findByIdAndTenantId(targetId, "tenant-a"))
        .thenReturn(Optional.of(tenantAdmin));
    when(userRepository.findByIdAndTenantId("user-b", "tenant-a")).thenReturn(Optional.empty());

    assertThrows(
        PermissionDeniedException.class,
        () -> useCase.resetTwoFactor(targetId, "tenant-admin", "tenant-a", Role.TENANT_ADMIN));
    assertThrows(
        PermissionDeniedException.class,
        () -> useCase.resetTwoFactor(targetId, targetId, "tenant-a", Role.ADMIN));
    assertThrows(
        ResourceNotFoundException.class,
        () -> useCase.resetTwoFactor("user-b", "admin", "tenant-a", Role.ADMIN));
    assertThrows(
        PermissionDeniedException.class,
        () -> useCase.resetTwoFactor(targetId, "operator", "tenant-a", Role.OPERATOR));
    verify(authentication, never()).resetTwoFactor(any());
  }

  @Test
  @DisplayName("Usuário sem role administrativa recebe acesso negado")
  void listUsers_asOperator_shouldBeForbidden() {
    assertThrows(
        PermissionDeniedException.class, () -> useCase.listUsers("tenant-a", Role.OPERATOR));
    verifyNoInteractions(userRepository);
  }

  @Test
  @DisplayName("TENANT_ADMIN não pode administrar outro TENANT_ADMIN")
  void updateStatus_tenantAdminTarget_shouldBeForbidden() {
    User target = user("other-admin", Role.TENANT_ADMIN, "tenant-a");
    String targetId = target.getId();
    when(userRepository.findByIdAndTenantId(targetId, "tenant-a")).thenReturn(Optional.of(target));

    assertThrows(
        PermissionDeniedException.class,
        () -> useCase.updateStatus(targetId, false, "tenant-admin", "tenant-a", Role.TENANT_ADMIN));
    verify(userRepository, never()).save(any());
  }

  @Test
  @DisplayName("ADMIN não pode atribuir SUPER_ADMIN")
  void updateRole_toSuperAdmin_shouldBeForbidden() {
    User operator = user("operator", Role.OPERATOR, "tenant-a");
    String operatorId = operator.getId();
    when(userRepository.findByIdAndTenantId(operatorId, "tenant-a"))
        .thenReturn(Optional.of(operator));

    assertThrows(
        PermissionDeniedException.class,
        () -> useCase.updateRole(operatorId, Role.SUPER_ADMIN, "admin", "tenant-a", Role.ADMIN));
    assertEquals(Role.OPERATOR, operator.getRole());
    verify(userRepository, never()).save(any());
  }

  @Test
  @DisplayName("Administrador não pode alterar a própria role")
  void updateRole_self_shouldBeForbidden() {
    User actor = user("admin", Role.ADMIN, "tenant-a");
    String actorId = actor.getId();
    when(userRepository.findByIdAndTenantId(actorId, "tenant-a")).thenReturn(Optional.of(actor));

    assertThrows(
        PermissionDeniedException.class,
        () -> useCase.updateRole(actorId, Role.OPERATOR, actorId, "tenant-a", Role.ADMIN));
  }

  @Test
  @DisplayName("Criação sempre associa o usuário ao tenant autenticado")
  void createUser_shouldUseAuthenticatedTenant() {
    when(tenantRepository.findById("tenant-a")).thenReturn(Optional.of(activeTenant("tenant-a")));
    when(userRepository.existsByUsernameAndTenantId("pedro@email.com", "tenant-a"))
        .thenReturn(false);
    when(userRepository.countByTenantIdAndRole("tenant-a", Role.OPERATOR)).thenReturn(0L);
    when(userRepository.save(any(User.class)))
        .thenAnswer(
            invocation -> {
              User saved = invocation.getArgument(0);
              saved.setId("pedro-id");
              return saved;
            });

    User result =
        useCase.createUser(
            "Pedro",
            "PEDRO@email.com",
            "password123",
            Role.OPERATOR,
            "tenant-a",
            Role.TENANT_ADMIN);

    assertEquals("tenant-a", result.getTenantId());
    assertEquals("pedro@email.com", result.getUsername());
    assertTrue(result.isActive());
  }

  @Test
  @DisplayName("E-mail que já é de outra loja da conta não vira um segundo usuário")
  void createUser_withEmailFromAnotherStore_shouldBeRefused() {
    Tenant second = activeTenant("tenant-b");
    second.setNetworkId("tenant-a");
    Tenant first = activeTenant("tenant-a");
    first.setName("Centro");
    when(tenantRepository.findById("tenant-b")).thenReturn(Optional.of(second));
    when(tenantRepository.findNetwork("tenant-a")).thenReturn(List.of(first, second));
    when(userRepository.existsByUsernameAndTenantId("pedro@email.com", "tenant-b"))
        .thenReturn(false);
    when(userRepository.existsByUsernameAndTenantId("pedro@email.com", "tenant-a"))
        .thenReturn(true);

    BusinessException error =
        assertThrows(
            BusinessException.class,
            () ->
                useCase.createUser(
                    "Pedro",
                    "pedro@email.com",
                    "password123",
                    Role.OPERATOR,
                    "tenant-b",
                    Role.TENANT_ADMIN));

    assertTrue(error.getMessage().contains("Centro"));
    verifyNoInteractions(authentication);
  }

  private User user(String id, Role role, String tenantId) {
    return new User(id, id, "hash", role, tenantId);
  }

  private Tenant activeTenant(String id) {
    Tenant tenant = new Tenant();
    tenant.setId(id);
    tenant.setPlanId("enterprise");
    tenant.setStatus(TenantStatus.ACTIVE);
    return tenant;
  }
}
