package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleEventPublisherPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleCompletedEvent;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.SaleReturn;
import com.binitech.pdv.domain.SaleReturnRequest;
import com.binitech.pdv.domain.SaleReturnedEvent;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ProductUnit;
import com.binitech.pdv.utils.enums.RefundMethod;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SaleFiscalPublisherTest {

  @Mock private SaleEventPublisherPort eventPublisher;
  @Mock private SaleRepositoryPort saleRepository;
  @Mock private ProductRepositoryPort productRepository;
  private SaleFiscalPublisher publisher;

  @BeforeEach
  void setUp() {
    publisher =
        new SaleFiscalPublisher(
            eventPublisher, saleRepository, productRepository, ZoneId.of("America/Sao_Paulo"));
  }

  @Test
  @DisplayName("O evento leva o nome de quem vendeu, ou o login sem o domínio do e-mail")
  void eventCarriesOperatorName() {
    UserRepositoryPort users = mock(UserRepositoryPort.class);
    SaleFiscalPublisher withUsers =
        new SaleFiscalPublisher(
            eventPublisher,
            saleRepository,
            productRepository,
            users,
            ZoneId.of("America/Sao_Paulo"));
    Sale sale = sale();
    sale.setUserId("u1");
    User named = new User();
    named.setName("  Ana Lúcia ");
    named.setUsername("ana@example.com");
    when(users.findByIdAndTenantId("u1", "t1")).thenReturn(Optional.of(named));
    assertEquals("Ana Lúcia", withUsers.toEvent(sale, Map.of("p1", product())).operatorName());

    User onlyLogin = new User();
    onlyLogin.setUsername("caixa1@example.com");
    when(users.findByIdAndTenantId("u1", "t1")).thenReturn(Optional.of(onlyLogin));
    assertEquals("caixa1", withUsers.toEvent(sale, Map.of("p1", product())).operatorName());

    when(users.findByIdAndTenantId("u1", "t1")).thenReturn(Optional.empty());
    assertNull(withUsers.toEvent(sale, Map.of("p1", product())).operatorName());
    assertNull(publisher.toEvent(sale, Map.of("p1", product())).operatorName());
  }

  private Sale sale() {
    SaleItem item = new SaleItem();
    item.setProductId("p1");
    item.setProductDescription("Refrigerante");
    item.setQuantity(Quantity.of(2));
    item.setUnitPrice(5.5);
    item.setSubtotal(11.0);
    Payment payment = new Payment();
    payment.setMethod(PaymentMethod.PIX);
    payment.setAmount(11.0);
    Sale sale = new Sale();
    sale.setId("s1");
    sale.setTenantId("t1");
    sale.setItems(List.of(item));
    sale.setPayments(List.of(payment));
    sale.setTimestamp(LocalDateTime.of(2026, 10, 31, 12, 0));
    sale.setCustomerCpf("52998224725");
    sale.setFiscalPending(true);
    return sale;
  }

  private Product product() {
    Product product = new Product();
    product.setId("p1");
    product.setBarcode("7894900011517");
    product.setNcm("22021000");
    product.setCfop("5102");
    product.setCsosn("102");
    product.setClassTrib("200003");
    product.setSimplesActivity("02");
    return product;
  }

  @Test
  @DisplayName("Publica a venda com os dados fiscais do produto e marca como enviada")
  void publishesAndMarks() {
    Sale sale = sale();
    when(eventPublisher.publishCompleted(any())).thenReturn(true);

    publisher.publish(sale, Map.of("p1", product()));

    ArgumentCaptor<SaleCompletedEvent> event = ArgumentCaptor.forClass(SaleCompletedEvent.class);
    verify(eventPublisher).publishCompleted(event.capture());
    SaleCompletedEvent sent = event.getValue();
    assertEquals("t1", sent.tenantId());
    assertEquals("52998224725", sent.consumerCpf());
    assertEquals("2026-10-31T15:00:00Z", sent.occurredAt().toString());
    assertEquals("22021000", sent.items().get(0).ncm());
    assertEquals("7894900011517", sent.items().get(0).barcode());
    assertEquals("200003", sent.items().get(0).classTrib());
    assertEquals("02", sent.items().get(0).simplesActivity());
    assertEquals(new BigDecimal("11.00"), sent.items().get(0).total());
    assertEquals("PIX", sent.payments().get(0).method());
    verify(saleRepository).markFiscalPublished("s1");
    assertFalse(sale.isFiscalPending());
  }

  @Test
  @DisplayName("Se o RabbitMQ falhar, a venda continua pendente para o reenvio")
  void failureKeepsPending() {
    Sale sale = sale();
    when(eventPublisher.publishCompleted(any())).thenReturn(false);
    when(productRepository.findById("p1")).thenReturn(Optional.empty());

    publisher.publish(sale, Map.of());

    verify(saleRepository, never()).markFiscalPublished(any());
    assertTrue(sale.isFiscalPending());
  }

  @Test
  @DisplayName("O reenvio busca as vendas pendentes e completa os dados do produto no banco")
  void republishesPending() {
    Sale pending = sale();
    when(saleRepository.findFiscalPending(200)).thenReturn(List.of(pending));
    when(productRepository.findById("p1")).thenReturn(Optional.of(product()));
    when(eventPublisher.publishCompleted(any())).thenReturn(true);

    assertEquals(1, publisher.publishPending(200));
    verify(saleRepository).markFiscalPublished("s1");
  }

  @Test
  @DisplayName("Produto apagado não impede o envio: NCM fica vazio para o padrão da loja")
  void missingProduct() {
    when(productRepository.findById("p1")).thenReturn(Optional.empty());

    SaleCompletedEvent event = publisher.toEvent(sale(), Map.of());

    assertNull(event.items().get(0).ncm());
    assertNull(event.items().get(0).classTrib());
    assertNull(event.items().get(0).simplesActivity());
    assertEquals("Refrigerante", event.items().get(0).description());
  }

  private Sale saleWithReturns() {
    Sale sale = sale();
    sale.registerReturn(
        new SaleReturnRequest(Map.of("p1", Quantity.of(1)), RefundMethod.PIX, "Defeito", true),
        "r1",
        "u1",
        LocalDateTime.of(2026, 11, 1, 10, 0));
    sale.registerReturn(
        new SaleReturnRequest(Map.of("p1", Quantity.of(1)), RefundMethod.PIX, null, true),
        "r2",
        "u1",
        LocalDateTime.of(2026, 11, 1, 11, 0));
    sale.getReturns().forEach(r -> r.setFiscalPending(true));
    return sale;
  }

  @Test
  @DisplayName("Publica a devolução com dados fiscais e marca só ela como enviada")
  void publishesReturn() {
    Sale sale = saleWithReturns();
    SaleReturn first = sale.getReturns().get(0);
    when(productRepository.findById("p1")).thenReturn(Optional.of(product()));
    when(eventPublisher.publishReturned(any())).thenReturn(true);

    publisher.publishReturn(sale, first);

    ArgumentCaptor<SaleReturnedEvent> event = ArgumentCaptor.forClass(SaleReturnedEvent.class);
    verify(eventPublisher).publishReturned(event.capture());
    SaleReturnedEvent sent = event.getValue();
    assertEquals("r1", sent.returnId());
    assertEquals("s1", sent.saleId());
    assertEquals("52998224725", sent.consumerCpf());
    assertEquals("Defeito", sent.reason());
    assertEquals("2026-11-01T13:00:00Z", sent.occurredAt().toString());
    assertEquals("22021000", sent.items().get(0).ncm());
    assertEquals("5102", sent.items().get(0).cfop());
    assertEquals(new BigDecimal("5.50"), sent.items().get(0).total());
    assertFalse(sent.fullReturn());
    verify(saleRepository).markReturnFiscalPublished("s1", "r1");
    assertFalse(first.isFiscalPending());
    assertTrue(sale.getReturns().get(1).isFiscalPending());
  }

  @Test
  @DisplayName("A devolução que completa a venda vai marcada como total")
  void lastReturnIsFull() {
    Sale sale = saleWithReturns();
    when(productRepository.findById("p1")).thenReturn(Optional.empty());

    assertFalse(publisher.toReturnEvent(sale, sale.getReturns().get(0)).fullReturn());
    assertTrue(publisher.toReturnEvent(sale, sale.getReturns().get(1)).fullReturn());
  }

  @Test
  @DisplayName("Falha no RabbitMQ mantém a devolução pendente; o reenvio publica as pendentes")
  void returnOutbox() {
    Sale sale = saleWithReturns();
    when(productRepository.findById("p1")).thenReturn(Optional.of(product()));
    when(eventPublisher.publishReturned(any())).thenReturn(false);

    publisher.publishReturn(sale, sale.getReturns().get(0));
    verify(saleRepository, never()).markReturnFiscalPublished(any(), any());
    assertTrue(sale.getReturns().get(0).isFiscalPending());

    when(eventPublisher.publishReturned(any())).thenReturn(true);
    when(saleRepository.findReturnFiscalPending(200)).thenReturn(List.of(sale));
    assertEquals(2, publisher.publishPendingReturns(200));
    verify(saleRepository).markReturnFiscalPublished("s1", "r1");
    verify(saleRepository).markReturnFiscalPublished("s1", "r2");

    sale.getReturns().get(0).setFiscalPending(false);
    publisher.publishReturn(sale, sale.getReturns().get(0));
    verify(eventPublisher, times(3)).publishReturned(any());
  }

  @Test
  @DisplayName("Item em KG vai para a NFC-e com unidade KG e a quantidade fracionada")
  void weightItemGoesAsKg() {
    Sale sale = sale();
    SaleItem cheese = new SaleItem("p1", "Queijo", new BigDecimal("0.350"), 39.90, 20.00);
    cheese.setUnit(ProductUnit.KG);
    sale.setItems(List.of(cheese));

    SaleCompletedEvent.Item item = publisher.toEvent(sale, Map.of()).items().get(0);

    assertThat(item.unit()).isEqualTo("KG");
    assertThat(item.quantity()).isEqualTo(new BigDecimal("0.350"));
    assertThat(item.total()).isEqualByComparingTo("13.97");
    assertThat(item.unitPrice()).isEqualByComparingTo("39.90");
  }

  @Test
  @DisplayName("Item antigo sem unidade continua indo como UN")
  void legacyItemGoesAsUnit() {
    SaleCompletedEvent.Item item = publisher.toEvent(sale(), Map.of()).items().get(0);

    assertThat(item.unit()).isEqualTo("UN");
    assertThat(item.quantity()).isEqualTo(new BigDecimal("2.000"));
  }
}
