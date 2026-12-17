package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.CustomerRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CustomerDirectoryTest {

  private final InMemoryCustomers customers = new InMemoryCustomers();
  private final CustomerDirectory directory = new CustomerDirectory(customers, Clock.systemUTC());

  private static Sale creditSale(String id, String name, String phone) {
    Sale sale = new Sale();
    sale.setId(id);
    sale.setTenantId("t1");
    sale.setCustomerName(name);
    sale.setCustomerPhone(phone);
    sale.setPayments(List.of(new Payment(PaymentMethod.CREDIARIO, 10.0)));
    return sale;
  }

  @Test
  @DisplayName("Venda no fiado cadastra o cliente uma vez só, mesmo com outra grafia do nome")
  void creditSaleRegistersOnce() {
    Sale first = creditSale("s1", "  Dona   Maria ", "(11) 98888-7777");
    Sale second = creditSale("s2", "maria souza", "+55 11 98888-7777");
    Sale neighbor = creditSale("s3", "João", "11988887777");
    directory.registerCreditCustomer(first, "t1");
    directory.registerCreditCustomer(second, "t1");
    directory.registerCreditCustomer(neighbor, "t1");

    assertThat(second.getCustomerId()).isEqualTo(first.getCustomerId());
    assertThat(neighbor.getCustomerId()).isNotEqualTo(first.getCustomerId());
    assertThat(customers.byId.values())
        .extracting(Customer::name)
        .containsExactly("Dona Maria", "João");
    assertThat(customers.byId.values().iterator().next().phone()).isEqualTo("11988887777");
  }

  @Test
  @DisplayName("Venda à vista ou sem nome não cria cadastro")
  void onlyCreditRegisters() {
    Sale cash = creditSale("s1", "Ana", "11988887777");
    cash.setPayments(List.of(new Payment(PaymentMethod.CASH, 10.0)));
    directory.registerCreditCustomer(cash, "t1");
    directory.registerCreditCustomer(creditSale("s2", " ", "11988887777"), "t1");
    assertThat(customers.byId).isEmpty();
  }

  @Test
  @DisplayName("A mesma pessoa em lojas diferentes são dois cadastros")
  void storesAreSeparate() {
    Customer one = directory.resolve("t1", "Ana", "11988887777").orElseThrow();
    Customer two = directory.resolve("t2", "Ana", "11988887777").orElseThrow();
    assertThat(one.id()).isNotEqualTo(two.id());
  }

  @Test
  @DisplayName("Cliente escolhido no caixa define o nome e o telefone da venda")
  void identifiesChosenCustomer() {
    Customer ana = directory.resolve("t1", "Ana Lima", "11988887777").orElseThrow();
    Sale sale = creditSale("s1", "Digitado errado", "000");
    sale.setCustomerId(ana.id());
    directory.identify(sale, "t1");
    assertThat(sale.getCustomerName()).isEqualTo("Ana Lima");
    assertThat(sale.getCustomerPhone()).isEqualTo("(11) 98888-7777");
  }

  @Test
  @DisplayName("Cliente de outra loja ou excluído é recusado, menos em venda que já aconteceu")
  void refusesUnknownCustomer() {
    Customer ana = directory.resolve("t2", "Ana", "11988887777").orElseThrow();
    Sale sale = creditSale("s1", "Ana", "11988887777");
    sale.setCustomerId(ana.id());
    assertThatThrownBy(() -> directory.identify(sale, "t1")).isInstanceOf(BusinessException.class);

    sale.setOffline(true);
    directory.identify(sale, "t1");
    assertThat(sale.getCustomerId()).isNull();
    assertThat(sale.getCustomerName()).isEqualTo("Ana");
  }

  @Test
  @DisplayName("Falha no cadastro não impede a venda")
  void registryFailureDoesNotBlockTheSale() {
    CustomerRepositoryPort broken = mock(CustomerRepositoryPort.class);
    when(broken.findByPhone(anyString(), anyString())).thenThrow(new IllegalStateException());
    Sale sale = creditSale("s1", "Ana", "11988887777");
    CustomerDirectory failing = new CustomerDirectory(broken, Clock.systemUTC());
    assertThatCode(() -> failing.registerCreditCustomer(sale, "t1")).doesNotThrowAnyException();
    assertThat(sale.getCustomerId()).isNull();
  }

  @Test
  @DisplayName("A carga inicial liga as vendas antigas e para quando não há mais o que ligar")
  void backfillLinksOldSales() {
    SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
    Sale recent = creditSale("s2", "Maria Souza", "11988887777");
    Sale old = creditSale("s1", "Dona Maria", "(11) 98888-7777");
    Sale broken = creditSale("s0", "Dona Maria", "(11) 98888-7777");
    when(sales.findCreditSalesWithoutCustomer(anyInt()))
        .thenReturn(List.of(recent, old, broken), List.of(broken));
    when(sales.linkCustomer(anyString(), anyString(), anyString()))
        .thenAnswer(invocation -> !"s0".equals(invocation.getArgument(0)));

    assertThat(new CustomerBackfill(sales, directory).run()).isEqualTo(2);

    assertThat(customers.byId).hasSize(1);
    Customer maria = customers.byId.values().iterator().next();
    assertThat(maria.name()).isEqualTo("Maria Souza");
    verify(sales).linkCustomer("s2", "t1", maria.id());
    verify(sales).linkCustomer("s1", "t1", maria.id());
    verify(sales, times(2)).findCreditSalesWithoutCustomer(CustomerBackfill.BATCH);
    verify(sales, never()).save(org.mockito.ArgumentMatchers.any());
  }
}
