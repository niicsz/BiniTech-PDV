package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.pdv.application.ports.inbound.PosSettingsUseCasePort.PosSettingsChange;
import com.binitech.pdv.application.ports.outbound.PosSettingsRepositoryPort;
import com.binitech.pdv.domain.PosSettings;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ReceiptPrint;
import com.binitech.pdv.utils.enums.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PosSettingsUseCaseImplTest {

  private static final Instant NOW = Instant.parse("2026-12-18T14:00:00Z");

  private final InMemorySettings repository = new InMemorySettings();
  private final PosSettingsUseCaseImpl useCase =
      new PosSettingsUseCaseImpl(repository, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  @DisplayName("Loja que nunca salvou recebe a ordem atual e a pergunta do comprovante")
  void defaultsWhenNeverSaved() {
    PosSettings settings = useCase.settings("t1");
    assertThat(settings.receiptPrint()).isEqualTo(ReceiptPrint.ASK);
    assertThat(settings.paymentMethods())
        .containsExactly(
            PaymentMethod.CASH,
            PaymentMethod.CREDIT_CARD,
            PaymentMethod.DEBIT_CARD,
            PaymentMethod.PIX,
            PaymentMethod.CREDIARIO);
  }

  @Test
  @DisplayName("O administrador salva a ordem e as formas ligadas, e cada loja vê a sua")
  void adminSavesOrder() {
    List<PaymentMethod> order = List.of(PaymentMethod.PIX, PaymentMethod.CASH);
    PosSettings saved =
        useCase.update("t1", Role.TENANT_ADMIN, change(ReceiptPrint.NEVER, order, 0));
    assertThat(saved.paymentMethods()).containsExactly(PaymentMethod.PIX, PaymentMethod.CASH);
    assertThat(saved.updatedAt()).isEqualTo(NOW);
    assertThat(useCase.settings("t1").receiptPrint()).isEqualTo(ReceiptPrint.NEVER);
    assertThat(useCase.settings("t2").receiptPrint()).isEqualTo(ReceiptPrint.ASK);
  }

  @Test
  @DisplayName("Operador não muda as preferências")
  void operatorCannotChange() {
    List<PaymentMethod> cash = List.of(PaymentMethod.CASH);
    PosSettingsChange change1 = change(ReceiptPrint.ALWAYS, cash, 0);
    assertThatThrownBy(() -> useCase.update("t1", Role.OPERATOR, change1))
        .isInstanceOf(PermissionDeniedException.class);
    PosSettingsChange change2 = change(ReceiptPrint.ALWAYS, cash, 0);
    assertThatThrownBy(() -> useCase.update("t1", null, change2))
        .isInstanceOf(PermissionDeniedException.class);
    assertThat(repository.saved).isEmpty();
  }

  @Test
  @DisplayName("Recusa lista vazia, forma repetida e falta da escolha do comprovante")
  void refusesInvalidSettings() {
    List<PaymentMethod> none = List.of();
    List<PaymentMethod> twice = List.of(PaymentMethod.PIX, PaymentMethod.PIX);
    List<PaymentMethod> cash = List.of(PaymentMethod.CASH);
    PosSettingsChange change3 = change(ReceiptPrint.ASK, none, 0);
    assertThatThrownBy(() -> useCase.update("t1", Role.TENANT_ADMIN, change3))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("pelo menos uma");
    PosSettingsChange change4 = change(ReceiptPrint.ASK, twice, 0);
    assertThatThrownBy(() -> useCase.update("t1", Role.TENANT_ADMIN, change4))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("uma vez só");
    PosSettingsChange change5 = change(null, cash, 0);
    assertThatThrownBy(() -> useCase.update("t1", Role.TENANT_ADMIN, change5))
        .isInstanceOf(BusinessException.class);
    assertThat(repository.saved).isEmpty();
  }

  @Test
  @DisplayName("Guarda a taxa de serviço com duas casas e recusa fora de 0% a 30%")
  void serviceFee() {
    List<PaymentMethod> cash = List.of(PaymentMethod.CASH);
    assertThat(useCase.settings("t1").serviceFeePercent()).isZero();
    assertThat(
            useCase
                .update("t1", Role.TENANT_ADMIN, change(ReceiptPrint.ASK, cash, 12.345))
                .serviceFeePercent())
        .isEqualTo(12.35);
    PosSettingsChange change6 = change(ReceiptPrint.ASK, cash, 30.01);
    assertThatThrownBy(() -> useCase.update("t1", Role.TENANT_ADMIN, change6))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("30%");
    PosSettingsChange change7 = change(ReceiptPrint.ASK, cash, -1);
    assertThatThrownBy(() -> useCase.update("t1", Role.TENANT_ADMIN, change7))
        .isInstanceOf(BusinessException.class);
    assertThat(useCase.settings("t1").serviceFeePercent()).isEqualTo(12.35);
  }

  private static PosSettingsChange change(
      ReceiptPrint receiptPrint, List<PaymentMethod> methods, double fee) {
    return new PosSettingsChange(receiptPrint, methods, fee);
  }

  private static final class InMemorySettings implements PosSettingsRepositoryPort {
    private final Map<String, PosSettings> saved = new HashMap<>();

    @Override
    public Optional<PosSettings> findByTenantId(String tenantId) {
      return Optional.ofNullable(saved.get(tenantId));
    }

    @Override
    public PosSettings save(PosSettings settings) {
      saved.put(settings.tenantId(), settings);
      return settings;
    }
  }
}
