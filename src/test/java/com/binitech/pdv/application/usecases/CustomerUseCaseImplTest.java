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
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CreditRequest;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CustomerAccount;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CustomerDraft;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.Operator;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.StoreCreditAdjustment;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CustomerUseCaseImplTest {

  private static final Operator OPERATOR = new Operator("o1", "caixa1", "t1", Role.OPERATOR);
  private static final Operator MANAGER = new Operator("g1", "gabi", "t1", Role.TENANT_ADMIN);

  private final InMemoryCustomers customers = new InMemoryCustomers();
  private final InMemoryStoreCredits credits = new InMemoryStoreCredits();
  private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
  private final CashSessionRepositoryPort cash = mock(CashSessionRepositoryPort.class);
  private final CustomerUseCaseImpl useCase =
      new CustomerUseCaseImpl(
          customers,
          sales,
          cash,
          new CustomerDirectory(customers, Clock.systemUTC()),
          new StoreCreditLedger(credits, customers, Clock.systemUTC()),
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
  @DisplayName("Só o administrador lança crédito, com motivo, e nunca abaixo de zero")
  void adjustsStoreCredit() {
    String id = useCase.create(OPERATOR, draft("Ana", "11988887777")).customer().id();
    StoreCreditAdjustment gift = new StoreCreditAdjustment(true, 50.0, " vale ", "r1");

    assertThatThrownBy(() -> useCase.adjustStoreCredit(OPERATOR, id, gift))
        .isInstanceOf(PermissionDeniedException.class);
    useCase.adjustStoreCredit(MANAGER, id, gift);
    assertThat(useCase.adjustStoreCredit(MANAGER, id, gift).balance()).isEqualTo(50.0);

    StoreCreditAdjustment tooMuch = new StoreCreditAdjustment(false, 50.01, "erro", "r2");
    assertThatThrownBy(() -> useCase.adjustStoreCredit(MANAGER, id, tooMuch))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("R$ 50,00");
    StoreCreditAdjustment noReason = new StoreCreditAdjustment(true, 5.0, " ", "r3");
    assertThatThrownBy(() -> useCase.adjustStoreCredit(MANAGER, id, noReason))
        .hasMessageContaining("motivo");
    StoreCreditAdjustment nothing = new StoreCreditAdjustment(true, 0.001, "x", "r4");
    assertThatThrownBy(() -> useCase.adjustStoreCredit(MANAGER, id, nothing))
        .hasMessageContaining("maior que zero");

    assertThat(useCase.get(OPERATOR, id).storeCredit()).isEqualTo(50.0);
    assertThatThrownBy(() -> useCase.delete(MANAGER, id)).hasMessageContaining("crédito na loja");
    useCase.adjustStoreCredit(MANAGER, id, new StoreCreditAdjustment(false, 50.0, "fim", "r5"));
    assertThat(useCase.storeCredit(OPERATOR, id).entries()).hasSize(2);
    useCase.delete(MANAGER, id);
    assertThat(customers.byId).isEmpty();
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
    applyPayments();

    CreditReceipt receipt =
        useCase.receiveCredit(OPERATOR, request(List.of("s1", "s2", "s1"), null, null));

    assertThat(receipt).isEqualTo(new CreditReceipt(50.3, 2, 0));
    ArgumentCaptor<CreditPayment> payment = ArgumentCaptor.forClass(CreditPayment.class);
    verify(sales).addCreditPayment(eq(first), payment.capture());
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
    applyPayments();
    CreditRequest cashRequest = request(List.of("s1"), null, null);
    CreditRequest pixRequest = new CreditRequest(List.of("s1"), PaymentMethod.PIX, null, null);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, cashRequest))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Abra o caixa");
    assertThat(useCase.receiveCredit(MANAGER, pixRequest).amount()).isEqualTo(30);
  }

  @Test
  @DisplayName("Conta sem loja recebe o fiado das próprias vendas e não o de uma loja")
  void accountWithoutStoreReceivesOnlyItsOwnCredit() {
    Operator platform = new Operator("a1", "admin", null, Role.SUPER_ADMIN);
    openSale("s1", null, 30);
    openSale("s2", "t1", 30);
    applyPayments();
    CreditRequest own = request(List.of("s1"), null, null);
    CreditRequest fromStore = request(List.of("s2"), null, null);

    assertThatThrownBy(() -> useCase.receiveCredit(platform, fromStore))
        .isInstanceOf(ResourceNotFoundException.class);
    verify(sales, never()).addCreditPayment(any(), any());
    assertThat(useCase.receiveCredit(platform, own)).isEqualTo(new CreditReceipt(30, 1, 0));
  }

  @Test
  @DisplayName("A loja não recebe fiado de venda sem loja")
  void storeDoesNotReceiveCreditWithoutStore() {
    openSale("s1", null, 30);
    CreditRequest request = request(List.of("s1"), null, null);

    assertThatThrownBy(() -> useCase.receiveCredit(MANAGER, request))
        .isInstanceOf(ResourceNotFoundException.class);
    verify(sales, never()).addCreditPayment(any(), any());
  }

  @Test
  @DisplayName("Recusa venda de outra loja, já recebida, sem forma de pagamento ou sem venda")
  void refusesInvalidReceipts() {
    openCash("o1");
    openSale("s1", "t2", 30);
    openSale("s2", "t1", 30).setPaid(true);
    openSale("s3", "t1", 30);
    CreditRequest other = request(List.of("s1"), null, null);
    CreditRequest paid = request(List.of("s3", "s2"), null, null);
    CreditRequest open = request(List.of("s3"), null, null);
    CreditRequest onCredit = new CreditRequest(List.of("s3"), PaymentMethod.CREDIARIO, null, null);
    CreditRequest none = request(List.of(), null, null);
    CreditRequest zero = request(List.of("s3"), 0.0, null);
    CreditRequest tooMuch = request(List.of("s3"), 30.01, null);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, other))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, paid))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, onCredit))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, none))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, zero))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("maior que zero");
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, tooMuch))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("R$ 30,00");
    verify(sales, never()).addCreditPayment(any(), any());

    when(sales.addCreditPayment(any(), any())).thenReturn(false);
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, open))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("acabou de mudar");
  }

  @Test
  @DisplayName("Pagamento menor que a dívida abate das vendas mais antigas primeiro")
  void partialPaymentPaysOldestFirst() {
    openCash("o1");
    Sale older = openSale("s1", "t1", 30);
    older.setTimestamp(LocalDateTime.of(2026, 12, 1, 10, 0));
    Sale newer = openSale("s2", "t1", 20);
    newer.setTimestamp(LocalDateTime.of(2026, 12, 10, 10, 0));
    applyPayments();

    CreditReceipt receipt =
        useCase.receiveCredit(OPERATOR, request(List.of("s2", "s1"), 40.0, "r1"));

    assertThat(receipt).isEqualTo(new CreditReceipt(40, 2, 10));
    assertThat(older.getOpenCredit()).isZero();
    assertThat(older.isPaid()).isTrue();
    assertThat(newer.getOpenCredit()).isEqualTo(10);
    assertThat(newer.isPaid()).isFalse();
    assertThat(newer.getCreditPayments())
        .singleElement()
        .satisfies(p -> assertThat(p.amount()).isEqualTo(10))
        .satisfies(p -> assertThat(p.requestId()).isEqualTo("r1"));

    CreditRequest again = request(List.of("s2"), 5.0, "r1");
    assertThatThrownBy(() -> useCase.receiveCredit(OPERATOR, again))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("já foi registrado");

    CreditReceipt rest = useCase.receiveCredit(OPERATOR, request(List.of("s2"), 4.5, "r2"));
    assertThat(rest).isEqualTo(new CreditReceipt(4.5, 1, 5.5));
    assertThat(newer.creditReceived()).isEqualTo(14.5);
    assertThat(newer.getOpenCredit()).isEqualTo(5.5);
  }

  @Test
  @DisplayName("Se uma venda muda no meio do recebimento, para ali e devolve só o que entrou")
  void stopsAtTheFirstConflict() {
    openCash("o1");
    Sale older = openSale("s1", "t1", 10);
    older.setTimestamp(LocalDateTime.of(2026, 12, 1, 10, 0));
    Sale newer = openSale("s2", "t1", 10);
    newer.setTimestamp(LocalDateTime.of(2026, 12, 2, 10, 0));
    Sale last = openSale("s3", "t1", 10);
    last.setTimestamp(LocalDateTime.of(2026, 12, 3, 10, 0));
    when(sales.addCreditPayment(any(), any()))
        .thenAnswer(
            call -> {
              Sale sale = call.getArgument(0);
              if (sale == newer) {
                return false;
              }
              sale.addCreditPayment(call.getArgument(1));
              return true;
            });

    CreditReceipt receipt =
        useCase.receiveCredit(OPERATOR, request(List.of("s1", "s2", "s3"), null, null));

    assertThat(receipt).isEqualTo(new CreditReceipt(10, 1, 20));
    verify(sales, never()).addCreditPayment(eq(last), any());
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

  @Test
  @DisplayName("Cada parte recebida entra no caixa de quem recebeu")
  void eachPartCountsInItsCashSession() {
    CashSession session = new CashSession();
    session.setId("cx1");
    Sale sale = new Sale();
    sale.setCashSessionId("antigo");
    sale.setPayments(List.of(new Payment(PaymentMethod.CREDIARIO, 50.0)));
    sale.addCreditPayment(payment(10, PaymentMethod.CASH, "cx1"));
    sale.addCreditPayment(payment(15.25, PaymentMethod.CASH, "cx1"));
    sale.addCreditPayment(payment(5, PaymentMethod.PIX, "cx2"));

    CashSessionSummary summary = CashSessionSummary.of(session, List.of(sale));

    assertThat(summary.creditReceivedCash()).isEqualTo(25.25);
    assertThat(summary.expectedCash()).isEqualTo(25.25);
    assertThat(summary.creditReceived()).doesNotContainKey(PaymentMethod.PIX);
    assertThat(sale.getOpenCredit()).isEqualTo(19.75);
    assertThat(sale.isPaid()).isFalse();
    assertThat(sale.getCreditVersion()).isEqualTo(3);
  }

  @Test
  @DisplayName("O que falta pagar desconta a devolução e o que já foi pago")
  void openCreditDiscountsReturnsAndPayments() {
    Sale sale = new Sale();
    sale.setPayments(List.of(new Payment(PaymentMethod.CREDIARIO, 50.0)));
    sale.setReturnedAmount(10);
    sale.addCreditPayment(payment(20, PaymentMethod.CASH, "cx1"));
    assertThat(sale.getOpenCredit()).isEqualTo(20);
    assertThat(sale.isPaid()).isFalse();
    sale.addCreditPayment(payment(20, PaymentMethod.CASH, "cx1"));
    assertThat(sale.getOpenCredit()).isZero();
    assertThat(sale.isPaid()).isTrue();
    assertThat(sale.creditReceipts()).hasSize(2);
  }

  private void applyPayments() {
    when(sales.addCreditPayment(any(), any()))
        .thenAnswer(
            call -> {
              Sale sale = call.getArgument(0);
              sale.addCreditPayment(call.getArgument(1));
              return true;
            });
  }

  private static CreditRequest request(List<String> ids, Double amount, String requestId) {
    return new CreditRequest(ids, PaymentMethod.CASH, amount, requestId);
  }

  private static CreditPayment payment(double amount, PaymentMethod method, String session) {
    return new CreditPayment(amount, method, null, "o1", "caixa1", session, null);
  }

  private static Sale received(String session, PaymentMethod method, double amount) {
    Sale sale = new Sale();
    sale.setCashSessionId("antigo");
    sale.setPaid(true);
    sale.setCreditPayment(new CreditPayment(amount, method, null, "o1", "caixa1", session, null));
    return sale;
  }
}
