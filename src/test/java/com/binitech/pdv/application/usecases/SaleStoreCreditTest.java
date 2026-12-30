package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.SaleReturn;
import com.binitech.pdv.domain.SaleReturnRequest;
import com.binitech.pdv.domain.StoreCreditEntry;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.RefundMethod;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.StoreCreditEntryType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SaleStoreCreditTest {

  private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
  private final ProductRepositoryPort products = mock(ProductRepositoryPort.class);
  private final InMemoryCustomers customers = new InMemoryCustomers();
  private final InMemoryStoreCredits credits = new InMemoryStoreCredits();
  private final SaleUseCaseImpl useCase =
      new SaleUseCaseImpl(
          sales,
          products,
          ZoneId.of("America/Sao_Paulo"),
          null,
          null,
          new SaleUseCaseImpl.Extras(
              null,
              null,
              null,
              new CustomerDirectory(customers, Clock.systemUTC()),
              new StoreCreditLedger(credits, customers, Clock.systemUTC())));

  @BeforeEach
  void setUp() {
    Instant now = Instant.now();
    customers.insert(new Customer("ana", "t1", "Ana", "11988887777", null, null, now, now));
    Product rice = new Product();
    rice.setId("p1");
    rice.setTenantId("t1");
    rice.setDescription("Arroz");
    rice.setPrice(50);
    rice.setStockQuantity(Quantity.of(100));
    rice.setActive(true);
    when(products.findById("p1")).thenReturn(Optional.of(rice));
    when(products.decreaseStock(anyString(), anyString(), any(BigDecimal.class))).thenReturn(true);
    when(products.decreaseStockUpTo(anyString(), anyString(), any(BigDecimal.class)))
        .thenAnswer(call -> call.getArgument(2));
    when(products.increaseStock(anyString(), anyString(), any(BigDecimal.class))).thenReturn(true);
    when(sales.appendReturn(any(Sale.class), anyInt())).thenReturn(true);
    when(sales.save(any(Sale.class)))
        .thenAnswer(
            call -> {
              Sale sale = call.getArgument(0);
              sale.setId("v1");
              when(sales.findById("v1")).thenReturn(Optional.of(sale));
              return sale;
            });
  }

  private void give(double amount) {
    credits.apply(
        "ana",
        "t1",
        new StoreCreditEntry(
            "vale", StoreCreditEntryType.GRANT, amount, null, "vale", Instant.now(), "g1", "gabi"));
  }

  private double balance() {
    return credits.find("ana", "t1").balance();
  }

  private static Sale sale(String customerId, int quantity, Payment... payments) {
    Sale sale = new Sale();
    sale.setItems(new ArrayList<>(List.of(new SaleItem("p1", null, Quantity.of(quantity), 0, 0))));
    sale.setPayments(new ArrayList<>(List.of(payments)));
    sale.setCustomerId(customerId);
    return sale;
  }

  private static Payment pay(PaymentMethod method, double amount) {
    return new Payment(method, amount);
  }

  private Sale sell(Sale sale) {
    return useCase.createSale(sale, "op1", "t1", Role.OPERATOR);
  }

  private SaleReturn giveBack(int quantity, RefundMethod method, String customerId) {
    Sale updated =
        useCase.registerReturn(
            "v1",
            new SaleReturnRequest(
                Map.of("p1", Quantity.of(quantity)), method, "troca", true, customerId),
            "g1",
            "t1",
            Role.TENANT_ADMIN);
    return updated.getReturns().getLast();
  }

  @Test
  @DisplayName("Crédito cobre parte da venda, o resto vai em dinheiro com troco")
  void paysPartWithCredit() {
    give(30);
    Sale sold =
        sell(sale("ana", 1, pay(PaymentMethod.STORE_CREDIT, 30), pay(PaymentMethod.CASH, 50)));

    assertThat(sold.getChange()).isEqualTo(30.0);
    assertThat(balance()).isZero();
    assertThat(credits.salesByEntry).containsValue("v1");
  }

  @Test
  @DisplayName("Sem saldo, sem cliente ou acima do total a venda não sai e o saldo não muda")
  void refusesInvalidUse() {
    give(80);
    Sale withoutBalance = sale("ana", 2, pay(PaymentMethod.STORE_CREDIT, 100));
    assertThatThrownBy(() -> sell(withoutBalance)).hasMessageContaining("R$ 80,00");
    Sale anonymous = sale(null, 1, pay(PaymentMethod.STORE_CREDIT, 50));
    assertThatThrownBy(() -> sell(anonymous)).hasMessageContaining("Identifique o cliente");
    Sale tooMuch = sale("ana", 1, pay(PaymentMethod.STORE_CREDIT, 60));
    assertThatThrownBy(() -> sell(tooMuch)).hasMessageContaining("passar do valor");
    Sale cardChange =
        sale("ana", 1, pay(PaymentMethod.STORE_CREDIT, 50), pay(PaymentMethod.CREDIT_CARD, 20));
    assertThatThrownBy(() -> sell(cardChange)).hasMessageContaining("passar do valor");

    assertThat(balance()).isEqualTo(80.0);
    verify(sales, never()).save(any());
  }

  @Test
  @DisplayName("Se a venda não for gravada, o crédito volta para o cliente")
  void failureGivesCreditBack() {
    give(50);
    when(sales.save(any(Sale.class))).thenThrow(new IllegalStateException("banco fora"));
    Sale request = sale("ana", 1, pay(PaymentMethod.STORE_CREDIT, 50));

    assertThatThrownBy(() -> sell(request)).isInstanceOf(IllegalStateException.class);
    assertThat(balance()).isEqualTo(50.0);
  }

  @Test
  @DisplayName("Venda sem internet não usa crédito")
  void offlineRefusesCredit() {
    give(50);
    Sale request = sale("ana", 1, pay(PaymentMethod.STORE_CREDIT, 50));
    request.setOffline(true);
    request.setClientSaleId("c1");
    request.setTimestamp(LocalDateTime.now());

    assertThatThrownBy(() -> sell(request)).hasMessageContaining("com internet");
    assertThat(balance()).isEqualTo(50.0);
  }

  @Test
  @DisplayName("Pix pago com crédito gasto no meio tempo: a venda sai e fica para conferência")
  void paidPixNeverLosesTheSale() {
    give(20);
    Sale request = sale("ana", 1, pay(PaymentMethod.STORE_CREDIT, 30), pay(PaymentMethod.PIX, 20));
    assertThatThrownBy(() -> useCase.authorizeSale(request, "op1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("R$ 20,00");

    request.setPaymentConfirmed(true);
    Sale sold = useCase.createSale(request, "op1", "t1");

    assertThat(sold.getReviewReason()).contains("Faltaram R$ 10,00");
    assertThat(balance()).isZero();
  }

  @Test
  @DisplayName("Devolução vira crédito para o cliente escolhido")
  void returnBecomesCredit() {
    sell(sale(null, 2, pay(PaymentMethod.CASH, 100)));
    assertThatThrownBy(() -> giveBack(1, RefundMethod.STORE_CREDIT, null))
        .hasMessageContaining("Escolha o cliente");
  }

  @Test
  @DisplayName("Crédito da devolução entra no saldo com a venda no extrato")
  void returnEntersStatement() {
    sell(sale(null, 2, pay(PaymentMethod.CASH, 100)));
    SaleReturn done = giveBack(1, RefundMethod.STORE_CREDIT, "ana");

    assertThat(done.getStoreCredit()).isEqualTo(50.0);
    assertThat(done.moneyRefunded()).isZero();
    assertThat(credits.find("ana", "t1").entries())
        .singleElement()
        .satisfies(
            entry -> {
              assertThat(entry.type()).isEqualTo(StoreCreditEntryType.RETURN);
              assertThat(entry.saleId()).isEqualTo("v1");
              assertThat(entry.amount()).isEqualTo(50.0);
            });
  }

  @Test
  @DisplayName("Venda paga em parte com crédito devolve em dinheiro só o que entrou em dinheiro")
  void creditNeverBecomesCash() {
    give(30);
    sell(sale("ana", 2, pay(PaymentMethod.STORE_CREDIT, 30), pay(PaymentMethod.CASH, 70)));

    SaleReturn first = giveBack(1, RefundMethod.CASH, null);
    assertThat(first.moneyRefunded()).isEqualTo(50.0);
    assertThat(balance()).isZero();

    SaleReturn second = giveBack(1, RefundMethod.CASH, null);
    assertThat(second.moneyRefunded()).isEqualTo(20.0);
    assertThat(second.getStoreCredit()).isEqualTo(30.0);
    assertThat(balance()).isEqualTo(30.0);
  }

  @Test
  @DisplayName("Venda com crédito e fiado abate a dívida e devolve o crédito")
  void debtAndCredit() {
    give(30);
    Sale request =
        sale("ana", 2, pay(PaymentMethod.STORE_CREDIT, 30), pay(PaymentMethod.CREDIARIO, 70));
    sell(request);

    SaleReturn done = giveBack(2, RefundMethod.DEBT_DEDUCTION, null);

    assertThat(done.moneyRefunded()).isEqualTo(70.0);
    assertThat(balance()).isEqualTo(30.0);
  }

  @Test
  @DisplayName("Devolução concorrente não deixa crédito a mais")
  void concurrentReturnUndoesCredit() {
    sell(sale("ana", 1, pay(PaymentMethod.CASH, 50)));
    when(sales.appendReturn(any(Sale.class), anyInt())).thenReturn(false);

    assertThatThrownBy(() -> giveBack(1, RefundMethod.STORE_CREDIT, null))
        .hasMessageContaining("outra devolução");
    assertThat(balance()).isZero();
  }
}
