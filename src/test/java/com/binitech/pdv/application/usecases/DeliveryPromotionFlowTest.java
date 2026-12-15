package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.OrderLine;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.OrderRequest;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.PlacedOrder;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.PublicStore;
import com.binitech.pdv.application.ports.inbound.PixUseCasePort;
import com.binitech.pdv.application.ports.inbound.SaleUseCasePort;
import com.binitech.pdv.application.ports.outbound.DeliveryCouponRepositoryPort;
import com.binitech.pdv.application.ports.outbound.DeliveryOrderRepositoryPort;
import com.binitech.pdv.application.ports.outbound.DeliveryStoreRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PromotionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.domain.DeliveryAddress;
import com.binitech.pdv.domain.DeliveryOrder;
import com.binitech.pdv.domain.DeliveryOrderItem;
import com.binitech.pdv.domain.DeliveryStore;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.utils.enums.DeliveryFulfillment;
import com.binitech.pdv.utils.enums.DeliveryOrderStatus;
import com.binitech.pdv.utils.enums.DeliveryPaymentMethod;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.PromotionKind;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DeliveryPromotionFlowTest {

  private static final String TENANT = "tenant-1";
  private static final String SLUG = "mercadinho";
  private static final Instant NOW = Instant.parse("2026-12-16T15:00:00Z");

  private final DeliveryStoreRepositoryPort stores = mock(DeliveryStoreRepositoryPort.class);
  private final DeliveryOrderRepositoryPort orders = mock(DeliveryOrderRepositoryPort.class);
  private final TenantRepositoryPort tenants = mock(TenantRepositoryPort.class);
  private final ProductRepositoryPort products = mock(ProductRepositoryPort.class);
  private final SaleUseCasePort sales = mock(SaleUseCasePort.class);
  private final PixUseCasePort pix = mock(PixUseCasePort.class);
  private final DeliveryCouponRepositoryPort coupons = mock(DeliveryCouponRepositoryPort.class);
  private final PromotionRepositoryPort promotions = mock(PromotionRepositoryPort.class);
  private final DeliveryUseCaseImpl useCase =
      new DeliveryUseCaseImpl(
          new DeliveryUseCaseImpl.Options(
              true,
              "https://www.binitechpdv.com.br",
              Clock.fixed(NOW, ZoneOffset.UTC),
              coupons,
              promotions),
          stores,
          orders,
          tenants,
          products,
          sales,
          pix);

  private Product coca;
  private Product escondido;

  @BeforeEach
  void setUp() {
    Tenant tenant = new Tenant();
    tenant.setId(TENANT);
    tenant.setSlug(SLUG);
    tenant.setName("Mercadinho Bom Preço");
    tenant.setStatus(TenantStatus.ACTIVE);
    when(tenants.findBySlug(SLUG)).thenReturn(Optional.of(tenant));
    DeliveryStore store = DeliveryStore.defaults(TENANT);
    store.setEnabled(true);
    store.setOpen(true);
    store.setWhatsapp("5511912345678");
    store.setDeliveryFee(5);
    when(stores.findByTenantId(TENANT)).thenReturn(Optional.of(store));
    when(stores.nextOrderNumber(TENANT)).thenReturn(7L);
    when(orders.save(any())).thenAnswer(inv -> inv.getArgument(0));
    coca = new Product();
    coca.setId("coca");
    coca.setDescription("Coca-Cola 2L");
    coca.setPrice(12.5);
    coca.setStockQuantity(Quantity.of(10));
    coca.setTenantId(TENANT);
    coca.setActive(true);
    coca.setDeliveryVisible(true);
    when(products.findById("coca")).thenReturn(Optional.of(coca));
    escondido = new Product();
    escondido.setId("escondido");
    escondido.setTenantId(TENANT);
  }

  private static Promotion leveTresPagueDois() {
    Promotion promotion = new Promotion();
    promotion.setId("leve3");
    promotion.setName("Leve 3 pague 2");
    promotion.setKind(PromotionKind.BUY_X_PAY_Y);
    promotion.setBuyQuantity(3);
    promotion.setPayQuantity(2);
    promotion.setProductIds(List.of("coca", "escondido"));
    promotion.setStartsAt(Instant.parse("2026-12-01T03:00:00Z"));
    promotion.setActive(true);
    promotion.setCreatedAt(Instant.parse("2026-12-01T03:00:00Z"));
    return promotion;
  }

  private static OrderRequest request(int quantity) {
    return new OrderRequest(
        "Ana Souza",
        "(11) 98888-7777",
        DeliveryFulfillment.DELIVERY,
        new DeliveryAddress("Rua das Flores", "120", null, "Centro", null),
        DeliveryPaymentMethod.CASH,
        null,
        null,
        List.of(new OrderLine("coca", quantity, null)),
        null,
        null);
  }

  @Test
  @DisplayName("Pedido do cardápio online ganha o leve e pague e guarda o nome da promoção")
  void orderGetsPromotion() {
    when(promotions.findByTenantId(TENANT)).thenReturn(List.of(leveTresPagueDois()));

    PlacedOrder placed = useCase.placeOrder(SLUG, request(3));

    DeliveryOrderItem item = placed.order().getItems().getFirst();
    assertThat(item.promotionDiscount()).isEqualTo(12.5);
    assertThat(item.promotionName()).isEqualTo("Leve 3 pague 2");
    assertThat(placed.order().getSubtotal()).isEqualTo(25.0);
    assertThat(placed.order().getTotal()).isEqualTo(30.0);
  }

  @Test
  @DisplayName("Cardápio mostra só as promoções que valem agora e só com os produtos visíveis")
  void publicStoreListsRunningPromotions() {
    Promotion ended = leveTresPagueDois();
    ended.setId("acabou");
    ended.setEndsAt(Instant.parse("2026-12-10T03:00:00Z"));
    when(promotions.findByTenantId(TENANT)).thenReturn(List.of(leveTresPagueDois(), ended));
    when(products.findDeliveryCatalog(TENANT)).thenReturn(List.of(coca));

    PublicStore store = useCase.getPublicStore(SLUG);

    assertThat(store.promotions()).hasSize(1);
    assertThat(store.promotions().getFirst().getProductIds()).containsExactly("coca");
  }

  @Test
  @DisplayName("Pedido concluído vira venda com o desconto da promoção no item")
  void completeCarriesPromotion() {
    DeliveryOrder order = new DeliveryOrder();
    order.setId("o1");
    order.setTenantId(TENANT);
    order.setStatus(DeliveryOrderStatus.DISPATCHED);
    order.setFulfillment(DeliveryFulfillment.DELIVERY);
    order.setPaymentMethod(DeliveryPaymentMethod.CASH);
    order.setItems(
        List.of(
            new DeliveryOrderItem(
                "coca", "Coca-Cola 2L", 12.5, 3, null, 12.5, "leve3", "Leve 3 pague 2")));
    order.recalculate(5);
    when(orders.findByIdAndTenantId("o1", TENANT)).thenReturn(Optional.of(order));
    when(orders.changeStatus(
            "o1", TENANT, DeliveryOrderStatus.DISPATCHED, DeliveryOrderStatus.COMPLETED))
        .thenReturn(true);
    Sale created = new Sale();
    created.setId("v1");
    when(sales.createSale(any(), eq("u1"), eq(TENANT))).thenReturn(created);

    useCase.complete("o1", PaymentMethod.CASH, "u1", TENANT);

    ArgumentCaptor<Sale> sale = ArgumentCaptor.forClass(Sale.class);
    verify(sales).createSale(sale.capture(), eq("u1"), eq(TENANT));
    assertThat(sale.getValue().getItems().getFirst().getPromotionDiscount()).isEqualTo(12.5);
    assertThat(sale.getValue().getItems().getFirst().getPromotionId()).isEqualTo("leve3");
    assertThat(sale.getValue().getPayments().getFirst().getAmount()).isEqualTo(25.0);
  }
}
