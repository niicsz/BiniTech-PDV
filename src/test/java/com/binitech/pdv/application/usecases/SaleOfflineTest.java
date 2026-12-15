package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.CashSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.CashSession;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SaleOfflineTest {

  private static final String CLIENT_SALE_ID = "0b6f3c1e-3d2a-4c55-9a77-2f1e5d8c9b01";

  @Mock private SaleRepositoryPort saleRepository;
  @Mock private ProductRepositoryPort productRepository;
  @Mock private CashSessionRepositoryPort cashSessions;
  @Mock private SaleFiscalPublisher fiscalPublisher;

  private SaleUseCaseImpl useCase;

  @BeforeEach
  void setUp() {
    useCase =
        new SaleUseCaseImpl(
            saleRepository,
            productRepository,
            ZoneId.of("America/Sao_Paulo"),
            fiscalPublisher,
            cashSessions);
  }

  private static Product product(boolean active, int stock) {
    Product product = new Product();
    product.setId("p1");
    product.setDescription("Refrigerante");
    product.setPrice(12.0);
    product.setCostPrice(6.0);
    product.setStockQuantity(Quantity.of(stock));
    product.setActive(active);
    product.setTenantId("t1");
    return product;
  }

  private static Sale offlineSale(LocalDateTime soldAt, double chargedPrice) {
    Sale sale = new Sale();
    SaleItem item = new SaleItem();
    item.setProductId("p1");
    item.setQuantity(Quantity.of(2));
    item.setUnitPrice(chargedPrice);
    sale.setItems(new ArrayList<>(List.of(item)));
    sale.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CASH, 20.0))));
    sale.setClientSaleId(CLIENT_SALE_ID);
    sale.setOffline(true);
    sale.setTimestamp(soldAt);
    return sale;
  }

  private static LocalDateTime now() {
    return LocalDateTime.now(ZoneId.systemDefault());
  }

  private void savesWithId() {
    when(saleRepository.save(any(Sale.class)))
        .thenAnswer(
            inv -> {
              Sale saved = inv.getArgument(0);
              saved.setId("s1");
              return saved;
            });
  }

  @Test
  @DisplayName("Venda sem internet entra com a hora, o preço cobrado e sem NFC-e")
  void offlineSaleKeepsWhatHappenedAtTheCounter() {
    LocalDateTime soldAt = now().minusHours(3).withNano(0);
    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID)).thenReturn(Optional.empty());
    when(productRepository.findById("p1")).thenReturn(Optional.of(product(true, 10)));
    when(productRepository.decreaseStockUpTo("p1", "t1", Quantity.of(2)))
        .thenReturn(Quantity.of(2));
    CashSession session = new CashSession();
    session.setId("cx1");
    when(cashSessions.findOpen("t1", "u1")).thenReturn(Optional.of(session));
    savesWithId();

    Sale created = useCase.createSale(offlineSale(soldAt, 10.0), "u1", "t1");

    assertThat(created.getTimestamp()).isEqualTo(soldAt);
    assertThat(created.getItems().getFirst().getUnitPrice()).isEqualTo(10.0);
    assertThat(created.getTotalAmount()).isEqualTo(20.0);
    assertThat(created.isOffline()).isTrue();
    assertThat(created.isFiscalPending()).isFalse();
    assertThat(created.getCashSessionId()).isEqualTo("cx1");
    verify(fiscalPublisher, never()).publish(any(), anyMap());
  }

  @Test
  @DisplayName("Venda sem internet não trava por estoque nem por produto desativado depois")
  void offlineSaleIgnoresStockAndInactiveProduct() {
    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID)).thenReturn(Optional.empty());
    when(productRepository.findById("p1")).thenReturn(Optional.of(product(false, 1)));
    when(productRepository.decreaseStockUpTo("p1", "t1", Quantity.of(2)))
        .thenReturn(Quantity.of(1));
    savesWithId();

    Sale created = useCase.createSale(offlineSale(now().minusMinutes(5), 10.0), "u1", "t1");

    assertThat(created.getId()).isEqualTo("s1");
    verify(productRepository, never()).decreaseStock(any(), any(), any());
  }

  @Test
  @DisplayName("Item sem preço na venda sem internet usa o preço do cadastro")
  void offlineItemWithoutPriceUsesCatalogPrice() {
    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID)).thenReturn(Optional.empty());
    when(productRepository.findById("p1")).thenReturn(Optional.of(product(true, 10)));
    when(productRepository.decreaseStockUpTo("p1", "t1", Quantity.of(2)))
        .thenReturn(Quantity.of(2));
    savesWithId();
    Sale sale = offlineSale(now().minusMinutes(5), 0);
    sale.getPayments().getFirst().setAmount(24.0);

    Sale created = useCase.createSale(sale, "u1", "t1");

    assertThat(created.getItems().getFirst().getUnitPrice()).isEqualTo(12.0);
  }

  @Test
  @DisplayName("Hora no futuro vira a hora do servidor")
  void futureTimestampBecomesNow() {
    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID)).thenReturn(Optional.empty());
    when(productRepository.findById("p1")).thenReturn(Optional.of(product(true, 10)));
    when(productRepository.decreaseStockUpTo("p1", "t1", Quantity.of(2)))
        .thenReturn(Quantity.of(2));
    savesWithId();
    LocalDateTime before = now();

    Sale created = useCase.createSale(offlineSale(now().plusDays(2), 10.0), "u1", "t1");

    assertThat(created.getTimestamp()).isBetween(before, now());
  }

  @Test
  @DisplayName("Venda sem internet com mais de 30 dias é recusada")
  void tooOldOfflineSaleIsRejected() {
    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID)).thenReturn(Optional.empty());
    Sale tooOld = offlineSale(now().minusDays(31), 10.0);

    assertThatThrownBy(() -> useCase.createSale(tooOld, "u1", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("30 dias");
    verify(saleRepository, never()).save(any());
  }

  @Test
  @DisplayName("Venda sem internet precisa do código do caixa e não fecha comanda")
  void offlineSaleNeedsClientIdAndNoPreSale() {
    Sale withoutId = offlineSale(now(), 10.0);
    withoutId.setClientSaleId(" ");
    assertThatThrownBy(() -> useCase.createSale(withoutId, "u1", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("código");

    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID)).thenReturn(Optional.empty());
    Sale withPreSale = offlineSale(now(), 10.0);
    withPreSale.setPreSaleId("c1");
    assertThatThrownBy(() -> useCase.createSale(withPreSale, "u1", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Comanda");
  }

  @Test
  @DisplayName("Reenvio com o mesmo código devolve a venda já registrada")
  void resendReturnsExistingSale() {
    Sale existing = new Sale();
    existing.setId("s1");
    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID)).thenReturn(Optional.of(existing));

    Sale result = useCase.createSale(offlineSale(now(), 10.0), "u1", "t1");

    assertThat(result).isSameAs(existing);
    verify(productRepository, never()).findById(any());
    verify(saleRepository, never()).save(any());
  }

  @Test
  @DisplayName("Dois envios ao mesmo tempo: o segundo devolve o estoque e a venda do primeiro")
  void concurrentResendReturnsStockAndExistingSale() {
    Sale existing = new Sale();
    existing.setId("s1");
    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(existing));
    when(productRepository.findById("p1")).thenReturn(Optional.of(product(true, 10)));
    when(productRepository.decreaseStockUpTo("p1", "t1", Quantity.of(2)))
        .thenReturn(Quantity.of(2));
    when(saleRepository.save(any(Sale.class))).thenThrow(new IllegalStateException("duplicada"));

    Sale result = useCase.createSale(offlineSale(now(), 10.0), "u1", "t1");

    assertThat(result).isSameAs(existing);
    verify(productRepository).increaseStock("p1", "t1", Quantity.of(2));
  }

  @Test
  @DisplayName(
      "Venda com internet com código guardado ainda usa o preço do cadastro e vai para a NFC-e")
  void onlineSaleWithClientIdKeepsCatalogPriceAndFiscal() {
    when(saleRepository.findByClientSaleId("t1", CLIENT_SALE_ID)).thenReturn(Optional.empty());
    when(productRepository.findById("p1")).thenReturn(Optional.of(product(true, 10)));
    when(productRepository.decreaseStock("p1", "t1", Quantity.of(2))).thenReturn(true);
    savesWithId();
    Sale sale = offlineSale(null, 1.0);
    sale.setOffline(false);
    sale.getPayments().getFirst().setAmount(24.0);

    Sale created = useCase.createSale(sale, "u1", "t1");

    assertThat(created.getItems().getFirst().getUnitPrice()).isEqualTo(12.0);
    assertThat(created.isFiscalPending()).isTrue();
    assertThat(created.getClientSaleId()).isEqualTo(CLIENT_SALE_ID);
    verify(fiscalPublisher).publish(any(), anyMap());
  }

  @Test
  @DisplayName("Código em branco é ignorado na venda com internet")
  void blankClientIdIsIgnoredOnline() {
    when(productRepository.findById("p1")).thenReturn(Optional.of(product(true, 10)));
    when(productRepository.decreaseStock("p1", "t1", Quantity.of(2))).thenReturn(true);
    savesWithId();
    Sale sale = offlineSale(null, 1.0);
    sale.setOffline(false);
    sale.setClientSaleId("");
    sale.getPayments().getFirst().setAmount(24.0);

    Sale created = useCase.createSale(sale, "u1", "t1");

    assertThat(created.getClientSaleId()).isNull();
    verify(saleRepository, never()).findByClientSaleId(any(), any());
    assertThat(BigDecimal.valueOf(created.getTotalAmount())).isEqualByComparingTo("24");
  }
}
