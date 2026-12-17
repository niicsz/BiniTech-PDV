package com.binitech.pdv.adapters.inbound.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.binitech.pdv.adapters.inbound.web.generated.model.CashSessionDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.CloseCashSessionDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PaymentMethodEnum;
import com.binitech.pdv.adapters.inbound.web.generated.model.PaymentTotalDTO;
import com.binitech.pdv.application.ports.inbound.CashSessionUseCasePort;
import com.binitech.pdv.application.ports.inbound.CashSessionUseCasePort.CashSessionView;
import com.binitech.pdv.domain.CashSession;
import com.binitech.pdv.domain.CashSessionSummary;
import com.binitech.pdv.utils.enums.CashSessionStatus;
import com.binitech.pdv.utils.enums.PaymentMethod;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class CashSessionBlindCountTest {

  private final CashSessionUseCasePort cashSessions = mock(CashSessionUseCasePort.class);
  private final CashSessionController controller =
      new CashSessionController(cashSessions, new AuthenticatedUserProvider());

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private static void loginAs(String role) {
    UsernamePasswordAuthenticationToken principal =
        new UsernamePasswordAuthenticationToken(
            "user1", "loja", List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    principal.setDetails("tenant1");
    SecurityContextHolder.getContext().setAuthentication(principal);
  }

  private static CashSessionView closedSession() {
    CashSession session = new CashSession();
    session.setId("cx1");
    session.setUserId("user1");
    session.setStatus(CashSessionStatus.OPEN);
    session.setOpeningAmount(100.0);
    CashSessionSummary summary =
        new CashSessionSummary(
            3,
            90.0,
            0,
            0,
            Map.of(PaymentMethod.CASH, 50.0, PaymentMethod.PIX, 40.0),
            50.0,
            0,
            0,
            0,
            150.0,
            Map.of(PaymentMethod.CASH, 12.0, PaymentMethod.PIX, 7.0));
    session.close("user1", LocalDateTime.of(2026, 12, 11, 18, 0), 140.0, null, summary);
    return new CashSessionView(session, summary, 0);
  }

  @Test
  @DisplayName("Operador não vê esperado nem diferença, nem depois de fechar o caixa")
  void operatorNeverSeesDifference() {
    loginAs("OPERATOR");
    when(cashSessions.get(any(), eq("cx1"))).thenReturn(closedSession());

    CashSessionDTO dto = controller.getCashSession("cx1").getBody();

    assertThat(dto.getCountedAmount()).isEqualTo(140.0);
    assertThat(dto.getDifference()).isNull();
    assertThat(dto.getOpeningAmount()).isNull();
    assertThat(dto.getMovements()).isEmpty();
    assertThat(dto.getSummary().getExpectedCash()).isNull();
    assertThat(dto.getSummary().getCashSales()).isNull();
    assertThat(dto.getSummary().getSalesTotal()).isEqualTo(90.0);
    assertThat(dto.getSummary().getReceivedByMethod())
        .extracting(PaymentTotalDTO::getMethod)
        .containsExactly(PaymentMethodEnum.PIX);
    assertThat(dto.getSummary().getCreditReceived())
        .extracting(PaymentTotalDTO::getMethod)
        .containsExactly(PaymentMethodEnum.PIX);
  }

  @Test
  @DisplayName("Fechamento devolvido ao operador também vem sem a diferença")
  void closeResponseIsBlindForOperator() {
    loginAs("OPERATOR");
    when(cashSessions.close(any(), eq("cx1"), any(), any())).thenReturn(closedSession());

    CashSessionDTO dto =
        controller
            .closeCashSession("cx1", new CloseCashSessionDTO().countedAmount(140.0))
            .getBody();

    assertThat(dto.getDifference()).isNull();
    assertThat(dto.getSummary().getExpectedCash()).isNull();
  }

  @Test
  @DisplayName("Administrador vê esperado, diferença e o dinheiro recebido")
  void adminSeesEverything() {
    loginAs("TENANT_ADMIN");
    when(cashSessions.get(any(), eq("cx1"))).thenReturn(closedSession());

    CashSessionDTO dto = controller.getCashSession("cx1").getBody();

    assertThat(dto.getDifference()).isEqualTo(-10.0);
    assertThat(dto.getOpeningAmount()).isEqualTo(100.0);
    assertThat(dto.getSummary().getExpectedCash()).isEqualTo(150.0);
    assertThat(dto.getSummary().getReceivedByMethod()).hasSize(2);
  }
}
