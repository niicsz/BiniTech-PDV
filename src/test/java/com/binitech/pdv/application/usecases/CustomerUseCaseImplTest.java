package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CreditReceipt;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CustomerAccount;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CustomerDraft;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.Operator;
import com.binitech.pdv.application.ports.outbound.CashSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.CashSession;
import com.binitech.pdv.domain.CashSessionSummary;
import com.binitech.pdv.domain.CreditPayment;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.Role;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CustomerUseCaseImplTest {

  private static final Operator OPERATOR = new Operator("o1", "caixa1", "t1", Role.OPERATOR);
  private static final Operator MANAGER = new Operator("g1", "gabi", "t1", Role.TENANT_ADMIN);

  private final InMemoryCustomers customers = new InMemoryCustomers();
  private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
  private final CashSessionRepositoryPort cash = mock(CashSessionRepositoryPort.class);
  private final CustomerUseCaseImpl useCase =
      new CustomerUseCaseImpl(
          customers,
          sales,
          cash,
          new CustomerDirectory(customers, Clock.systemUTC()),
          Clock.systemUTC());

  private static CustomerDraft draft(String name, String phone) {
    return new CustomerDraft(name, phone, "529.982.247-25", "  mora na esquina ");
  }

  private Sale openSale(String id, String tenantId, double credit) {
    Sale sale = new Sale();
    sale.setId(id);
    sale.setTenantId(tenantId);
    sale.setUserId("outro-operador");
    sale.setPayments(
        List.of(
            new Payment(PaymentMethod.CASH, 5.0), new Payment(PaymentMethod.CREDIARIO, credit)));
    when(sales.findById(id)).thenReturn(Optional.of(sale));
    return sale;
  }

  private void openCash(String userId) {
    CashSession session = new CashSession();
    session.setId("cx1");
    when(cash.findOpen("t1", userId)).thenReturn(Optional.of(session));
  }

  @Test
  @DisplayName("Cadastra com os dados limpos e não repete a mesma pessoa")
  void createsCustomer() {
    CustomerAccount account = useCase.create(OPERATOR, draft(" Ana  Lima ", "(11) 98888-7777"));
    assertThat(account.customer().name()).isEqualTo("Ana Lima");
    assertThat(account.customer().phone()).isEqualTo("11988887777");
    assertThat(account.customer().document()).isEqualTo("52998224725");
    assertThat(account.customer().notes()).isEqualTo("mora na esquina");

    CustomerDraft repeated = draft("ana", "11988887777");
    assertThatThrownBy(() -> useCase.create(OPERATOR, repeated))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Ana Lima");
    useCase.create(OPERATOR, draft("Pedro", "11988887777"));
    assertThat(customers.byId).hasSize(2);
  }

  @Test
  @DisplayName("Altera o próprio cadastro sem acusar repetição")
  void updatesCustomer() {
    String id = useCase.create(OPERATOR, draft("Ana", "11988887777")).customer().id();
    CustomerAccount changed = useCase.update(OPERATOR, id, draft("Ana Lima", "11988887777"));
    assertThat(changed.customer().name()).isEqualTo("Ana Lima");
    assertThat(changed.customer().id()).isEqualTo(id);
    Operator otherStore = new Operator("g2", "outra", "t2", Role.TENANT_ADMIN);
    assertThatThrownBy(() -> useCase.get(otherStore, id))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  @DisplayName("Só o administrador exclui, e nunca com fiado em aberto")
  void deletesOnlyWithoutDebt() {
    String id = useCase.create(OPERATOR, draft("Ana", "11988887777")).customer().id();
    Sale debt = openSale("s1", "t1", 30);
    when(sales.findOpenCreditByCustomer("t1", id)).thenReturn(List.of(debt), List.of());

    assertThatThrownBy(() -> useCase.delete(OPERATOR, id))
        .isInstanceOf(PermissionDeniedException.class);
    assertThatThrownBy(() -> useCase.delete(MANAGER, id))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("fiado em aberto");
    useCase.delete(MANAGER, id);
    assertThat(customers.byId).isEmpty();
  }

  @Test
  @DisplayName("O operador recebe fiado de venda feita por outro caixa, no caixa dele")
  void operatorReceivesCredit() {
    openCash("o1");
    Sale first = openSale("s1", "t1", 30.1);
    openSale("s2", "t1", 20.2);
    when(sales.settleCredit(any(), any())).thenReturn(true);

    CreditReceipt receipt =
        useCase.receiveCredit(OPERATOR, List.of("s1", "s2", "s1"), PaymentMethod.CASH);

    assertThat(receipt).isEqualTo(new CreditReceipt(50.3, 2));
    ArgumentCaptor<CreditPayment> payment = ArgumentCaptor.forClass(CreditPayment.class);
    verify(sales).settleCredit(eq(first), payment.capture());
    assertThat(payment.getValue().amount()).isEqualTo(30.1);
    assertThat(payment.getValue().method()).isEqualTo(PaymentMethod.CASH);
    assertThat(payment.getValue().receivedBy()).isEqualTo("o1");
    assertThat(payment.getValue().cashSessionId()).isEqualTo("cx1");
  }

  @Test
  @DisplayName("Operador sem caixa aberto não recebe; administrador recebe")
  void operatorNeedsOpenCash() {
    openSale("s1", "t1", 30);
    when(cash.findOpen(anyString(), anyString())).thenReturn(Optional.empty());
    when(sales.settleCredit(any(), any())).thenReturn(true);
    List<String> ids = List.of("s1");
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, ids, PaymentMethod.CASH))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Abra o caixa");
    assertThat(useCase.receiveCredit(MANAGER, ids, PaymentMethod.PIX).amount()).isEqualTo(30);
  }

  @Test
  @DisplayName("Recusa venda de outra loja, já recebida, sem forma de pagamento ou sem venda")
  void refusesInvalidReceipts() {
    openCash("o1");
    openSale("s1", "t2", 30);
    openSale("s2", "t1", 30).setPaid(true);
    openSale("s3", "t1", 30);
    List<String> other = List.of("s1");
    List<String> paid = List.of("s3", "s2");
    List<String> open = List.of("s3");
    List<String> none = List.of();
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, other, PaymentMethod.CASH))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, paid, PaymentMethod.CASH))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, open, PaymentMethod.CREDIARIO))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, none, PaymentMethod.CASH))
        .isInstanceOf(BusinessException.class);
    verify(sales, never()).settleCredit(any(), any());

    when(sales.settleCredit(any(), any())).thenReturn(false);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, open, PaymentMethod.CASH))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("acabou de mudar");
  }

  @Test
  @DisplayName("Fiado recebido em dinheiro entra no esperado do caixa; em Pix, não")
  void receivedCreditCountsInTheCashSession() {
    CashSession session = new CashSession();
    session.setId("cx1");
    session.setOpeningAmount(100);
    Sale inCash = received("cx1", PaymentMethod.CASH, 30.5);
    Sale inPix = received("cx1", PaymentMethod.PIX, 20);
    Sale otherSession = received("cx2", PaymentMethod.CASH, 99);

    CashSessionSummary summary =
        CashSessionSummary.of(session, List.of(inCash, inPix, otherSession));

    assertThat(summary.expectedCash()).isEqualTo(130.5);
    assertThat(summary.creditReceivedCash()).isEqualTo(30.5);
    assertThat(summary.creditReceived())
        .containsEntry(PaymentMethod.PIX, 20.0)
        .containsEntry(PaymentMethod.CASH, 30.5);
    assertThat(summary.salesCount()).isZero();
    assertThat(summary.cashSales()).isZero();
  }

  private static Sale received(String session, PaymentMethod method, double amount) {
    Sale sale = new Sale();
    sale.setCashSessionId("antigo");
    sale.setPaid(true);
    sale.setCreditPayment(new CreditPayment(amount, method, null, "o1", "caixa1", session));
    return sale;
  }
}
