package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    PosSettings saved = useCase.update("t1", Role.TENANT_ADMIN, ReceiptPrint.NEVER, order);
    assertThat(saved.paymentMethods()).containsExactly(PaymentMethod.PIX, PaymentMethod.CASH);
    assertThat(saved.updatedAt()).isEqualTo(NOW);
    assertThat(useCase.settings("t1").receiptPrint()).isEqualTo(ReceiptPrint.NEVER);
    assertThat(useCase.settings("t2").receiptPrint()).isEqualTo(ReceiptPrint.ASK);
  }

  @Test
  @DisplayName("Operador não muda as preferências")
  void operatorCannotChange() {
    List<PaymentMethod> cash = List.of(PaymentMethod.CASH);
    assertThatThrownBy(() -> useCase.update("t1", Role.OPERATOR, ReceiptPrint.ALWAYS, cash))
        .isInstanceOf(PermissionDeniedException.class);
    assertThatThrownBy(() -> useCase.update("t1", null, ReceiptPrint.ALWAYS, cash))
        .isInstanceOf(PermissionDeniedException.class);
    assertThat(repository.saved).isEmpty();
  }

  @Test
  @DisplayName("Recusa lista vazia, forma repetida e falta da escolha do comprovante")
  void refusesInvalidSettings() {
    List<PaymentMethod> none = List.of();
    List<PaymentMethod> twice = List.of(PaymentMethod.PIX, PaymentMethod.PIX);
    List<PaymentMethod> cash = List.of(PaymentMethod.CASH);
    assertThatThrownBy(() -> useCase.update("t1", Role.TENANT_ADMIN, ReceiptPrint.ASK, none))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("pelo menos uma");
    assertThatThrownBy(() -> useCase.update("t1", Role.TENANT_ADMIN, ReceiptPrint.ASK, twice))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("uma vez só");
    assertThatThrownBy(() -> useCase.update("t1", Role.TENANT_ADMIN, null, cash))
        .isInstanceOf(BusinessException.class);
    assertThat(repository.saved).isEmpty();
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
