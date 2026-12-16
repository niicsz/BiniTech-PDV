package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PromotionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleEventPublisherPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleCompletedEvent;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.SaleReturnRequest;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.PromotionKind;
import com.binitech.pdv.utils.enums.RefundMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SalePromotionTest {

  private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

  @Mock private SaleRepositoryPort saleRepository;
  @Mock private ProductRepositoryPort productRepository;
  @Mock private PromotionRepositoryPort promotions;

  private SaleUseCaseImpl useCase;

  @BeforeEach
  void setUp() {
    useCase =
        new SaleUseCaseImpl(
            saleRepository,
            productRepository,
            ZONE,
            null,
            null,
            new SaleUseCaseImpl.Extras(null, promotions, null));
    lenient().when(productRepository.findById("p1")).thenReturn(Optional.of(product("p1", 5.0)));
    lenient().when(productRepository.findById("p2")).thenReturn(Optional.of(product("p2", 10.0)));
    lenient()
        .when(productRepository.decreaseStock(anyString(), anyString(), any(BigDecimal.class)))
        .thenReturn(true);
    lenient()
        .when(saleRepository.save(any(Sale.class)))
        .thenAnswer(
            inv -> {
              Sale saved = inv.getArgument(0);
              saved.setId("s1");
              return saved;
            });
  }

  private static Product product(String id, double price) {
    Product product = new Product();
    product.setId(id);
    product.setDescription("Produto " + id);
    product.setPrice(price);
    product.setCostPrice(1.0);
    product.setStockQuantity(Quantity.of(100));
    product.setActive(true);
    product.setTenantId("t1");
    return product;
  }

  private static Promotion running(String id, PromotionKind kind, String... productIds) {
    Promotion promotion = new Promotion();
    promotion.setId(id);
    promotion.setName("Promo " + id);
    promotion.setKind(kind);
    promotion.setProductIds(List.of(productIds));
    promotion.setStartsAt(Instant.now().minus(1, ChronoUnit.DAYS));
    promotion.setActive(true);
    promotion.setCreatedAt(Instant.now().minus(2, ChronoUnit.DAYS));
    return promotion;
  }

  private static Promotion buyThreePayTwo() {
    Promotion promotion = running("leve3", PromotionKind.BUY_X_PAY_Y, "p1");
    promotion.setBuyQuantity(3);
    promotion.setPayQuantity(2);
    return promotion;
  }

  private static Sale sale(double paid, SaleItem... items) {
    Sale sale = new Sale();
    sale.setItems(new ArrayList<>(List.of(items)));
    sale.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CASH, paid))));
    return sale;
  }

  private static SaleItem item(String productId, int quantity) {
    SaleItem item = new SaleItem();
    item.setProductId(productId);
    item.setQuantity(Quantity.of(quantity));
    return item;
  }

  @Test
  @DisplayName("Leve 3 pague 2 entra como desconto no item e baixa o total")
  void buyAndPayDiscountsTheLine() {
    when(promotions.findByTenantId("t1")).thenReturn(List.of(buyThreePayTwo()));

    Sale created = useCase.createSale(sale(20.0, item("p1", 3), item("p2", 1)), "u1", "t1");

    SaleItem promo = created.getItems().getFirst();
    assertThat(promo.getSubtotal()).isEqualTo(15.0);
    assertThat(promo.getPromotionDiscount()).isEqualTo(5.0);
    assertThat(promo.getPromotionName()).isEqualTo("Promo leve3");
    assertThat(promo.getRegularPrice()).isEqualTo(5.0);
    assertThat(created.getPromotionDiscount()).isEqualTo(5.0);
    assertThat(created.getTotalAmount()).isEqualTo(20.0);
  }

  @Test
  @DisplayName(
      "Preço promocional vira o preço do item e o desconto manual divide sobre o valor já promocional")
  void fixedPriceAndManualDiscount() {
    Promotion fixed = running("fixo", PromotionKind.FIXED_PRICE, "p2");
    fixed.setPrice(8.0);
    when(promotions.findByTenantId("t1")).thenReturn(List.of(fixed, buyThreePayTwo()));
    Sale request = sale(20.0, item("p1", 3), item("p2", 1));
    request.setDiscount(2.3);

    Sale created = useCase.createSale(request, "u1", "t1");

    assertThat(created.getItems().get(1).getUnitPrice()).isEqualTo(8.0);
    assertThat(created.getItems().get(1).getRegularPrice()).isEqualTo(10.0);
    assertThat(created.getTotalAmount()).isEqualTo(15.7);
    assertThat(Money.sum(created.getItems().stream().map(SaleItem::getDiscount))).isEqualTo(2.3);
    assertThat(Money.sum(created.getItems().stream().map(SaleItem::netSubtotal))).isEqualTo(15.7);
  }

  @Test
  @DisplayName("Sem promoção ativa o item fica com o preço normal")
  void noPromotionKeepsRegularPrice() {
    Promotion ended = buyThreePayTwo();
    ended.setEndsAt(Instant.now().minus(1, ChronoUnit.HOURS));
    when(promotions.findByTenantId("t1")).thenReturn(List.of(ended));

    Sale created = useCase.createSale(sale(15.0, item("p1", 3)), "u1", "t1");

    assertThat(created.getItems().getFirst().getPromotionDiscount()).isZero();
    assertThat(created.getItems().getFirst().getPromotionId()).isNull();
    assertThat(created.getTotalAmount()).isEqualTo(15.0);
  }

  @Test
  @DisplayName("O caixa não consegue mandar desconto de promoção numa venda com internet")
  void onlineSaleIgnoresClientDiscount() {
    when(promotions.findByTenantId("t1")).thenReturn(List.of());
    SaleItem forged = item("p1", 3);
    forged.setPromotionDiscount(14.0);
    forged.setPromotionId("leve3");
    Sale request = sale(1.0, forged);

    assertThatThrownBy(() -> useCase.createSale(request, "u1", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Pagamento insuficiente");
  }

  @Test
  @DisplayName("Venda sem internet mantém o desconto da promoção dado no caixa")
  void offlineSaleKeepsCounterPromotion() {
    when(promotions.findByTenantId("t1")).thenReturn(List.of(buyThreePayTwo()));
    when(saleRepository.findByClientSaleId("t1", "c1")).thenReturn(Optional.empty());
    when(productRepository.decreaseStockUpTo(anyString(), anyString(), any(BigDecimal.class)))
        .thenReturn(Quantity.of(3));
    SaleItem counter = item("p1", 3);
    counter.setUnitPrice(5.0);
    counter.setPromotionDiscount(5.0);
    counter.setPromotionId("leve3");
    Sale request = sale(10.0, counter);
    request.setOffline(true);
    request.setClientSaleId("c1");
    request.setTimestamp(LocalDateTime.now(ZoneId.systemDefault()).minusHours(1));

    Sale created = useCase.createSale(request, "u1", "t1");

    assertThat(created.getTotalAmount()).isEqualTo(10.0);
    assertThat(created.getItems().getFirst().getPromotionName()).isEqualTo("Promo leve3");
  }

  @Test
  @DisplayName("Venda sem internet com desconto de promoção maior que o item é recusada")
  void offlineSaleRejectsImpossibleDiscount() {
    when(promotions.findByTenantId("t1")).thenReturn(List.of());
    when(saleRepository.findByClientSaleId("t1", "c1")).thenReturn(Optional.empty());
    SaleItem counter = item("p1", 3);
    counter.setUnitPrice(5.0);
    counter.setPromotionDiscount(15.0);
    Sale request = sale(10.0, counter);
    request.setOffline(true);
    request.setClientSaleId("c1");
    request.setTimestamp(LocalDateTime.now(ZoneId.systemDefault()).minusHours(1));

    assertThatThrownBy(() -> useCase.createSale(request, "u1", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Desconto de promoção inválido");
  }

  @Test
  @DisplayName(
      "Pix confirmado depois do fim da promoção mantém o preço de quando a cobrança foi gerada")
  void pricedAtUsesChargeTime() {
    Promotion promotion = buyThreePayTwo();
    promotion.setEndsAt(Instant.now().minus(5, ChronoUnit.MINUTES));
    when(promotions.findByTenantId("t1")).thenReturn(List.of(promotion));
    Sale request = sale(10.0, item("p1", 3));
    request.setPricedAt(Instant.now().minus(10, ChronoUnit.MINUTES));

    Sale created = useCase.createSale(request, "u1", "t1");

    assertThat(created.getTotalAmount()).isEqualTo(10.0);
  }

  @Test
  @DisplayName("A NFC-e recebe o preço cheio e o desconto da promoção no item")
  void fiscalEventCarriesPromotionAsDiscount() {
    when(promotions.findByTenantId("t1")).thenReturn(List.of(buyThreePayTwo()));
    Sale created = useCase.createSale(sale(10.0, item("p1", 3)), "u1", "t1");

    SaleFiscalPublisher publisher =
        new SaleFiscalPublisher(
            mock(SaleEventPublisherPort.class), saleRepository, productRepository, ZONE);
    SaleCompletedEvent event = publisher.toEvent(created, Map.of("p1", product("p1", 5.0)));

    SaleCompletedEvent.Item fiscalItem = event.items().getFirst();
    assertThat(fiscalItem.total()).isEqualByComparingTo("15.00");
    assertThat(fiscalItem.discount()).isEqualByComparingTo("5.00");
  }

  @Test
  @DisplayName("Devolver uma das 3 unidades do leve e pague devolve a parte certa")
  void returnSharesThePromotion() {
    when(promotions.findByTenantId("t1")).thenReturn(List.of(buyThreePayTwo()));
    Sale created = useCase.createSale(sale(10.0, item("p1", 3)), "u1", "t1");

    SaleItem returned =
        created
            .registerReturn(
                new SaleReturnRequest(
                    Map.of("p1", Quantity.of(1)), RefundMethod.CASH, "troca", false),
                "r1",
                "u1",
                LocalDateTime.now())
            .getItems()
            .getFirst();

    assertThat(returned.netSubtotal()).isEqualTo(3.33);
  }
}
