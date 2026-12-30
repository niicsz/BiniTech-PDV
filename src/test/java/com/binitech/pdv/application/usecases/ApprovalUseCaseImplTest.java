package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.Actor;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.ApprovalRequest;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.Manager;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.OfflineRemoval;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort.SettingsUpdate;
import com.binitech.pdv.application.ports.outbound.PinHashPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.ManagerPin;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.TooManyRequestsException;
import com.binitech.pdv.utils.enums.ApprovalAction;
import com.binitech.pdv.utils.enums.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ApprovalUseCaseImplTest {

  private static final Instant NOW = Instant.parse("2026-12-16T18:00:00Z");
  private static final Actor MANAGER = new Actor("g1", "gabi", "t1", Role.TENANT_ADMIN);
  private static final Actor OPERATOR = new Actor("o1", "caixa1", "t1", Role.OPERATOR);
  private static final String PIN = "482915";

  private final InMemoryApprovals repository = new InMemoryApprovals();
  private final UserRepositoryPort users = mock(UserRepositoryPort.class);
  private final PinHashPort hashes =
      new PinHashPort() {
        @Override
        public String encode(String pin) {
          return "hash:" + pin;
        }

        @Override
        public boolean matches(String pin, String hash) {
          return hash.equals("hash:" + pin);
        }
      };
  private final ApprovalUseCaseImpl useCase =
      new ApprovalUseCaseImpl(
          repository,
          users,
          hashes,
          ZoneId.of("America/Sao_Paulo"),
          Clock.fixed(NOW, ZoneOffset.UTC));

  private final User manager = user("g1", "gabi", Role.TENANT_ADMIN, true);

  @BeforeEach
  void setUp() {
    manager.setName("Gabi");
    when(users.findByIdAndTenantId("g1", "t1")).thenReturn(Optional.of(manager));
    when(users.findAllByTenantId("t1")).thenReturn(List.of(manager));
  }

  private static User user(String id, String username, Role role, boolean active) {
    User user = new User(id, username, null, role, "t1");
    user.setActive(active);
    return user;
  }

  private void turnOn() {
    useCase.savePin(MANAGER, PIN);
    useCase.updateSettings(MANAGER, new SettingsUpdate(true, 10, true, true, null));
  }

  private static ApprovalRequest discount(String pin, double total, double discount) {
    return new ApprovalRequest(
        ApprovalAction.DISCOUNT, "g1", pin, total, discount, null, null, null);
  }

  @Test
  @DisplayName("Começa desligada e só liga depois de algum administrador ter PIN")
  void needsPinToTurnOn() {
    assertThat(useCase.settings(OPERATOR).settings().enabled()).isFalse();
    SettingsUpdate on = new SettingsUpdate(true, 10, true, true, null);
    assertThatThrownBy(() -> useCase.updateSettings(MANAGER, on))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Cadastre o seu PIN");

    turnOn();

    assertThat(useCase.settings(OPERATOR).settings().enabled()).isTrue();
    assertThat(useCase.settings(OPERATOR).managers()).containsExactly(new Manager("g1", "Gabi"));
    assertThat(useCase.settings(OPERATOR).ownPin()).isFalse();
    assertThat(useCase.settings(MANAGER).ownPin()).isTrue();
  }

  @Test
  @DisplayName("Operador não muda regra, não cadastra PIN e não vê o histórico")
  void operatorCannotManage() {
    SettingsUpdate off = new SettingsUpdate(false, 100, false, false, null);
    LocalDate today = LocalDate.of(2026, 12, 16);
    assertThatThrownBy(() -> useCase.updateSettings(OPERATOR, off))
        .isInstanceOf(PermissionDeniedException.class);
    assertThatThrownBy(() -> useCase.savePin(OPERATOR, PIN))
        .isInstanceOf(PermissionDeniedException.class);
    assertThatThrownBy(() -> useCase.list(OPERATOR, today, today))
        .isInstanceOf(PermissionDeniedException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"12345", "1234567", "12a456", "123456", "654321", "111111", "121212", ""})
  @DisplayName("Recusa PIN fora do formato ou fácil de adivinhar")
  void rejectsWeakPin(String pin) {
    assertThatThrownBy(() -> useCase.savePin(MANAGER, pin)).isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("PIN certo libera o desconto por 15 minutos e registra quem pediu e quem liberou")
  void approvesDiscount() {
    turnOn();

    Approval approval = useCase.approve(OPERATOR, discount(PIN, 100, 25));

    assertThat(approval.managerName()).isEqualTo("Gabi");
    assertThat(approval.operatorName()).isEqualTo("caixa1");
    assertThat(approval.expiresAt()).isEqualTo(NOW.plus(Approval.VALIDITY));
    assertThat(approval.usedAt()).isNull();
    assertThat(approval.covers("o1", 100, 25)).isTrue();
    assertThat(approval.covers("o1", 100, 25.01)).isFalse();
    assertThat(approval.covers("o1", 90, 25)).isFalse();
    assertThat(approval.covers("o2", 100, 25)).isFalse();
  }

  @Test
  @DisplayName("Retirada de item fica registrada como já usada")
  void approvesRemoval() {
    turnOn();

    Approval approval =
        useCase.approve(
            OPERATOR,
            new ApprovalRequest(
                ApprovalAction.REMOVE_ITEM, "g1", PIN, 0, 0, "2 x Arroz 5kg", null, null));

    assertThat(approval.usedAt()).isEqualTo(NOW);
    assertThat(approval.expiresAt()).isNull();
    assertThat(approval.description()).isEqualTo("2 x Arroz 5kg");
  }

  @Test
  @DisplayName("Cinco PINs errados bloqueiam, mesmo com o certo depois, até salvar um novo")
  void locksAfterFiveFailures() {
    turnOn();
    ApprovalRequest wrong = discount("999888", 100, 25);
    for (int left = ManagerPin.MAX_FAILURES - 1; left > 0; left--) {
      assertThatThrownBy(() -> useCase.approve(OPERATOR, wrong))
          .hasMessageContaining("Tentativas restantes: " + left);
    }
    assertThatThrownBy(() -> useCase.approve(OPERATOR, wrong)).hasMessageContaining("bloqueado");
    ApprovalRequest right = discount(PIN, 100, 25);
    assertThatThrownBy(() -> useCase.approve(OPERATOR, right))
        .isInstanceOf(TooManyRequestsException.class);

    useCase.savePin(MANAGER, "735204");

    assertThat(useCase.approve(OPERATOR, discount("735204", 100, 25)).id()).isNotBlank();
    assertThat(repository.failures).isEmpty();
  }

  @Test
  @DisplayName("PIN de quem deixou de ser administrador ou foi desativado não libera")
  void formerManagerCannotApprove() {
    turnOn();
    ApprovalRequest request = discount(PIN, 100, 25);

    manager.setRole(Role.OPERATOR);
    assertThatThrownBy(() -> useCase.approve(OPERATOR, request)).hasMessage("PIN incorreto.");
    assertThat(useCase.settings(OPERATOR).managers()).isEmpty();

    manager.setRole(Role.TENANT_ADMIN);
    manager.setActive(false);
    assertThatThrownBy(() -> useCase.approve(OPERATOR, request)).hasMessage("PIN incorreto.");
  }

  @Test
  @DisplayName("Gerente de outra loja não libera")
  void otherTenantManager() {
    turnOn();
    ApprovalRequest request =
        new ApprovalRequest(ApprovalAction.DISCOUNT, "g9", PIN, 100, 25, null, null, null);
    assertThatThrownBy(() -> useCase.approve(OPERATOR, request)).hasMessage("PIN incorreto.");
  }

  @Test
  @DisplayName("Desconto do tamanho do total não pode ser liberado")
  void rejectsFullDiscount() {
    turnOn();
    ApprovalRequest request = discount(PIN, 100, 100);
    assertThatThrownBy(() -> useCase.approve(OPERATOR, request))
        .hasMessageContaining("menor que o total");
  }

  @Test
  @DisplayName("Retirada sem internet entra sem gerente, com hora limitada e sem repetir")
  void registersOfflineRemovals() {
    OfflineRemoval future =
        new OfflineRemoval("r1", ApprovalAction.REMOVE_ITEM, "Leite", NOW.plusSeconds(600));
    OfflineRemoval past =
        new OfflineRemoval("r2", ApprovalAction.CLEAR_CART, "Carrinho", NOW.minusSeconds(600));

    useCase.registerOfflineRemovals(OPERATOR, List.of(future, past));
    useCase.registerOfflineRemovals(OPERATOR, List.of(past));

    assertThat(repository.approvals).hasSize(2);
    assertThat(repository.approvals.get("r1").createdAt()).isEqualTo(NOW);
    assertThat(repository.approvals.get("r2").createdAt()).isEqualTo(NOW.minusSeconds(600));
    assertThat(repository.approvals.get("r2").managerName()).isNull();
    List<OfflineRemoval> discount =
        List.of(new OfflineRemoval("r3", ApprovalAction.DISCOUNT, null, NOW));
    assertThatThrownBy(() -> useCase.registerOfflineRemovals(OPERATOR, discount))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("Histórico usa o dia de Brasília e no máximo 31 dias")
  void listsByBusinessDay() {
    useCase.registerOfflineRemovals(
        OPERATOR,
        List.of(
            new OfflineRemoval(
                "noite", ApprovalAction.REMOVE_ITEM, null, Instant.parse("2026-12-16T02:30:00Z"))));
    LocalDate dia15 = LocalDate.of(2026, 12, 15);
    LocalDate dia16 = LocalDate.of(2026, 12, 16);

    assertThat(useCase.list(MANAGER, dia15, dia15)).hasSize(1);
    assertThat(useCase.list(MANAGER, dia16, dia16)).isEmpty();
    LocalDate longAgo = dia16.minusDays(31);
    assertThatThrownBy(() -> useCase.list(MANAGER, longAgo, dia16)).hasMessageContaining("31 dias");
  }

  @Test
  @DisplayName("Liberação de fiado exige cliente e valor, e vale por tempo limitado")
  void approvesCredit() {
    turnOn();
    ApprovalRequest noCustomer =
        new ApprovalRequest(ApprovalAction.CREDIT, "g1", PIN, 60, 0, null, " ", null);
    ApprovalRequest noAmount =
        new ApprovalRequest(ApprovalAction.CREDIT, "g1", PIN, 0, 0, null, "Maria", null);
    assertThatThrownBy(() -> useCase.approve(OPERATOR, noCustomer))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.approve(OPERATOR, noAmount))
        .isInstanceOf(BusinessException.class);

    Approval approval =
        useCase.approve(
            OPERATOR,
            new ApprovalRequest(ApprovalAction.CREDIT, "g1", PIN, 60, 0, null, "Maria", null));
    assertThat(approval.customerName()).isEqualTo("Maria");
    assertThat(approval.usedAt()).isNull();
    assertThat(approval.expiresAt()).isNotNull();
  }

  @Test
  @DisplayName("Liberação de cancelamento guarda a venda e não sai sem ela")
  void cancellationNeedsSale() {
    turnOn();
    ApprovalRequest noSale =
        new ApprovalRequest(ApprovalAction.CANCEL_SALE, "g1", PIN, 60, 0, null, null, " ");
    assertThatThrownBy(() -> useCase.approve(OPERATOR, noSale))
        .isInstanceOf(BusinessException.class);

    Approval approval =
        useCase.approve(
            OPERATOR,
            new ApprovalRequest(ApprovalAction.CANCEL_SALE, "g1", PIN, 60, 0, null, null, "v1"));
    assertThat(approval.targetSaleId()).isEqualTo("v1");
    assertThat(approval.saleId()).isNull();
  }

  @Test
  @DisplayName("A regra do fiado vem ligada e só muda quando a tela manda o campo")
  void creditRuleStaysAsItWas() {
    turnOn();
    assertThat(useCase.settings(MANAGER).settings().guardCredit()).isTrue();
    useCase.updateSettings(MANAGER, new SettingsUpdate(true, 10, true, true, false));
    useCase.updateSettings(MANAGER, new SettingsUpdate(true, 20, true, true, null));
    assertThat(useCase.settings(MANAGER).settings().guardCredit()).isFalse();
  }
}
