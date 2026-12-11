package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.inbound.CashSessionUseCasePort.CashSessionView;
import com.binitech.pdv.application.ports.inbound.CashSessionUseCasePort.Operator;
import com.binitech.pdv.application.ports.outbound.CashSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.DeliveryOrderRepositoryPort;
import com.binitech.pdv.application.ports.outbound.EmailServicePort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.domain.CashClosingEmail;
import com.binitech.pdv.domain.CashSession;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.utils.enums.CashSessionStatus;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CashClosingEmailTest {

  private static final Operator OPERATOR = new Operator("u1", "maria", "t1", Role.OPERATOR);

  private final CashSessionRepositoryPort sessions = mock(CashSessionRepositoryPort.class);
  private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
  private final TenantRepositoryPort tenants = mock(TenantRepositoryPort.class);
  private final EmailServicePort emails = mock(EmailServicePort.class);
  private final CashSessionUseCaseImpl useCase =
      new CashSessionUseCaseImpl(
          sessions,
          sales,
          mock(DeliveryOrderRepositoryPort.class),
          Clock.fixed(Instant.parse("2026-12-11T21:00:00Z"), ZoneOffset.UTC),
          ZoneId.of("America/Sao_Paulo"),
          tenants,
          emails);

  private void openSessionWithCashSale() {
    CashSession session = new CashSession();
    session.setId("s1");
    session.setTenantId("t1");
    session.setUserId("u1");
    session.setOperatorName("Maria");
    session.setOpeningAmount(100.0);
    session.setOpenedAt(LocalDateTime.now());
    session.setStatus(CashSessionStatus.OPEN);
    Sale sale = new Sale();
    sale.setCashSessionId("s1");
    sale.setTotalAmount(30.0);
    sale.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CASH, 30.0))));
    when(sessions.findById("s1", "t1")).thenReturn(Optional.of(session));
    when(sales.findForCashSession("t1", "s1")).thenReturn(List.of(sale));
    when(sessions.close(any())).thenReturn(true);
  }

  private static Tenant tenant(String email) {
    Tenant tenant = new Tenant();
    tenant.setId("t1");
    tenant.setName("Mercadinho Bom Preço");
    tenant.setBillingEmail(email);
    return tenant;
  }

  @Test
  @DisplayName("Fechar o caixa manda o resumo para o e-mail da loja, com esperado e diferença")
  void sendsSummaryToStoreOwner() {
    openSessionWithCashSale();
    when(tenants.findById("t1")).thenReturn(Optional.of(tenant("dono@loja.com.br")));

    useCase.close(OPERATOR, "s1", 120.0, "faltou troco");

    ArgumentCaptor<CashClosingEmail> closing = ArgumentCaptor.forClass(CashClosingEmail.class);
    verify(emails)
        .sendCashClosingEmail(
            eq("dono@loja.com.br"), eq("Mercadinho Bom Preço"), closing.capture());
    assertThat(closing.getValue().operatorName()).isEqualTo("Maria");
    assertThat(closing.getValue().expectedCash()).isEqualTo(130.0);
    assertThat(closing.getValue().countedAmount()).isEqualTo(120.0);
    assertThat(closing.getValue().difference()).isEqualTo(-10.0);
    assertThat(closing.getValue().receivedByMethod()).containsEntry("CASH", 30.0);
    assertThat(closing.getValue().closedAt()).isEqualTo("11/12/2026 18:00");
    assertThat(closing.getValue().notes()).isEqualTo("faltou troco");
  }

  @Test
  @DisplayName("Loja sem e-mail cadastrado fecha o caixa sem enviar nada")
  void skipsWithoutEmail() {
    openSessionWithCashSale();
    when(tenants.findById("t1")).thenReturn(Optional.of(tenant(" ")));

    useCase.close(OPERATOR, "s1", 130.0, null);

    verify(emails, never()).sendCashClosingEmail(anyString(), anyString(), any());
  }

  @Test
  @DisplayName("Falha no envio do e-mail não desfaz o fechamento do caixa")
  void emailFailureDoesNotBreakClose() {
    openSessionWithCashSale();
    when(tenants.findById("t1")).thenReturn(Optional.of(tenant("dono@loja.com.br")));
    doThrow(new IllegalStateException("fila fora do ar"))
        .when(emails)
        .sendCashClosingEmail(anyString(), anyString(), any());

    CashSessionView view = useCase.close(OPERATOR, "s1", 130.0, null);

    assertThat(view.session().getStatus()).isEqualTo(CashSessionStatus.CLOSED);
    verify(sessions).close(any());
  }
}
