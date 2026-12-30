package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.inbound.SaleUseCasePort.SaleCancellation;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.enums.ApprovalAction;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.RefundMethod;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.SaleStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SaleCancellationTest {
  private static final SaleCancellation WITHOUT_APPROVAL =
      new SaleCancellation(RefundMethod.CASH, null);
  private static final SaleCancellation WITH_APPROVAL =
      new SaleCancellation(RefundMethod.CASH, "a1");

  private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
  private final ProductRepositoryPort products = mock(ProductRepositoryPort.class);
  private final InMemoryApprovals approvals = new InMemoryApprovals();
  private final SaleUseCaseImpl useCase =
      new SaleUseCaseImpl(
          sales,
          products,
          ZoneId.of("America/Sao_Paulo"),
          null,
          null,
          new SaleUseCaseImpl.Extras(
              null, null, new SaleApprovalGuard(approvals, Clock.systemUTC())));
  private Sale sale;

  @BeforeEach
  void setUp() {
    sale = new Sale();
    sale.setId("v1");
    sale.setTenantId("t1");
    sale.setUserId("op1");
    sale.setItems(
        new ArrayList<>(
            List.of(
                new SaleItem("p1", "Arroz 5kg", Quantity.of(2), 50.0, 30.0),
                new SaleItem("p2", "Feijão", Quantity.of(1), 10.0, 6.0))));
    sale.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CASH, 110.0))));
    sale.setTotalAmount(110.0);
    sale.setStatus(SaleStatus.COMPLETED);
    when(sales.findById("v1")).thenReturn(Optional.of(sale));
    when(sales.findLastOfOperator(eq("t1"), anyString(), any(Instant.class)))
        .thenReturn(Optional.of(sale));
    when(sales.appendReturn(any(Sale.class), anyInt())).thenReturn(true);
    when(products.increaseStock(anyString(), anyString(), any(BigDecimal.class))).thenReturn(true);
  }

  @Test
  @DisplayName("Administrador cancela a venda inteira e o estoque volta")
  void managerCancels() {
    Sale cancelled = useCase.cancelLastSale("v1", WITHOUT_APPROVAL, "op1", "t1", Role.TENANT_ADMIN);

    assertThat(cancelled.getStatus()).isEqualTo(SaleStatus.RETURNED);
    assertThat(cancelled.getReturnedAmount()).isEqualTo(110.0);
    assertThat(cancelled.getReturns())
        .singleElement()
        .satisfies(r -> assertThat(r.getReason()).isEqualTo(SaleUseCaseImpl.CANCELLATION_REASON));
    verify(products).increaseStock("p1", "t1", Quantity.of(2));
    verify(products).increaseStock("p2", "t1", Quantity.of(1));
  }

  @Test
  @DisplayName("Operador sem liberação não cancela")
  void operatorNeedsApproval() {
    assertThatThrownBy(
            () -> useCase.cancelLastSale("v1", WITHOUT_APPROVAL, "op1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("liberação do gerente");
    verify(sales, never()).appendReturn(any(), anyInt());
  }

  @Test
  @DisplayName("Operador com liberação cancela uma vez só")
  void approvalWorksOnce() {
    approvals.insert(approval("op1", "v1", 110.0));

    useCase.cancelLastSale("v1", WITH_APPROVAL, "op1", "t1", Role.OPERATOR);

    assertThat(approvals.find("a1", "t1").orElseThrow().saleId()).isEqualTo("v1");
    sale.setStatus(SaleStatus.COMPLETED);
    assertThatThrownBy(
            () -> useCase.cancelLastSale("v1", WITH_APPROVAL, "op1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("Liberação de outro valor ou de outro operador não serve")
  void approvalMustMatch() {
    approvals.insert(approval("op1", "v1", 90.0));
    assertThatThrownBy(
            () -> useCase.cancelLastSale("v1", WITH_APPROVAL, "op1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () -> useCase.cancelLastSale("v1", WITH_APPROVAL, "op2", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);
    verify(sales, never()).appendReturn(any(), anyInt());
  }

  @Test
  @DisplayName("Liberação de outra venda do mesmo valor não serve")
  void approvalBelongsToOneSale() {
    approvals.insert(approval("op1", "v0", 110.0));

    assertThatThrownBy(
            () -> useCase.cancelLastSale("v1", WITH_APPROVAL, "op1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("liberação do gerente");

    assertThat(approvals.find("a1", "t1").orElseThrow().usedAt()).isNull();
    verify(sales, never()).appendReturn(any(), anyInt());
  }

  @Test
  @DisplayName("Se o cancelamento falhar, a liberação volta a valer")
  void approvalIsReleasedOnFailure() {
    approvals.insert(approval("op1", "v1", 110.0));
    when(sales.appendReturn(any(Sale.class), anyInt())).thenReturn(false);

    assertThatThrownBy(
            () -> useCase.cancelLastSale("v1", WITH_APPROVAL, "op1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);

    assertThat(approvals.find("a1", "t1").orElseThrow().usedAt()).isNull();
  }

  @Test
  @DisplayName("Só a última venda pode ser cancelada no caixa")
  void onlyLastSale() {
    Sale newer = new Sale();
    newer.setId("v2");
    when(sales.findLastOfOperator(eq("t1"), anyString(), any(Instant.class)))
        .thenReturn(Optional.of(newer));

    assertThatThrownBy(
            () -> useCase.cancelLastSale("v1", WITHOUT_APPROVAL, "op1", "t1", Role.TENANT_ADMIN))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("última venda");
  }

  @Test
  @DisplayName("Venda já devolvida, no todo ou em parte, não é cancelada")
  void alreadyReturned() {
    for (SaleStatus status : List.of(SaleStatus.RETURNED, SaleStatus.PARTIALLY_RETURNED)) {
      sale.setStatus(status);
      assertThatThrownBy(
              () -> useCase.cancelLastSale("v1", WITHOUT_APPROVAL, "op1", "t1", Role.TENANT_ADMIN))
          .isInstanceOf(BusinessException.class);
    }
    verify(sales, never()).appendReturn(any(), anyInt());
  }

  @Test
  @DisplayName("Venda de outra loja não é encontrada")
  void otherStore() {
    assertThatThrownBy(
            () -> useCase.cancelLastSale("v1", WITHOUT_APPROVAL, "op1", "t2", Role.TENANT_ADMIN))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  @DisplayName("Sem o módulo de liberação, só o administrador cancela")
  void withoutApprovals() {
    SaleUseCaseImpl plain = new SaleUseCaseImpl(sales, products, ZoneId.of("America/Sao_Paulo"));

    assertThatThrownBy(
            () -> plain.cancelLastSale("v1", WITHOUT_APPROVAL, "op1", "t1", Role.OPERATOR))
        .isInstanceOf(PermissionDeniedException.class);
  }

  private static Approval approval(String operatorId, String targetSaleId, double total) {
    Instant now = Instant.now();
    return new Approval(
        "a1",
        "t1",
        ApprovalAction.CANCEL_SALE,
        operatorId,
        "Operador",
        "g1",
        "Gerente",
        total,
        0,
        null,
        now,
        now.plus(Approval.VALIDITY),
        null,
        null,
        null,
        targetSaleId);
  }
}
