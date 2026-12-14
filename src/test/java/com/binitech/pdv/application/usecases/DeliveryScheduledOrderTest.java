package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.OrderLine;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.OrderRequest;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.PlacedOrder;
import com.binitech.pdv.application.ports.inbound.PixUseCasePort;
import com.binitech.pdv.application.ports.inbound.SaleUseCasePort;
import com.binitech.pdv.application.ports.outbound.DeliveryCouponRepositoryPort;
import com.binitech.pdv.application.ports.outbound.DeliveryOrderRepositoryPort;
import com.binitech.pdv.application.ports.outbound.DeliveryStoreRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.domain.DeliveryCoupon;
import com.binitech.pdv.domain.DeliveryOrder;
import com.binitech.pdv.domain.DeliveryOrderItem;
import com.binitech.pdv.domain.DeliverySchedule;
import com.binitech.pdv.domain.DeliveryStore;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.CouponKind;
import com.binitech.pdv.utils.enums.DeliveryFulfillment;
import com.binitech.pdv.utils.enums.DeliveryOrderStatus;
import com.binitech.pdv.utils.enums.DeliveryPaymentMethod;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DeliveryScheduledOrderTest {

  private static final String TENANT = "tenant-1";
  private static final String SLUG = "padaria";
  private static final Instant SATURDAY_AFTERNOON = Instant.parse("2026-12-19T18:00:00Z");

  private final DeliveryStoreRepositoryPort stores = mock(DeliveryStoreRepositoryPort.class);
  private final DeliveryOrderRepositoryPort orders = mock(DeliveryOrderRepositoryPort.class);
  private final TenantRepositoryPort tenants = mock(TenantRepositoryPort.class);
  private final ProductRepositoryPort products = mock(ProductRepositoryPort.class);
  private final SaleUseCasePort sales = mock(SaleUseCasePort.class);
  private final PixUseCasePort pix = mock(PixUseCasePort.class);
  private final DeliveryCouponRepositoryPort coupons = mock(DeliveryCouponRepositoryPort.class);
  private final DeliveryUseCaseImpl useCase =
      new DeliveryUseCaseImpl(
          new DeliveryUseCaseImpl.Options(
              true,
              "https://www.binitechpdv.com.br",
              Clock.fixed(Instant.parse("2026-12-14T15:00:00Z"), ZoneOffset.UTC),
              coupons),
          stores,
          orders,
          tenants,
          products,
          sales,
          pix);

  private DeliveryStore store;

  @BeforeEach
  void setUp() {
    Tenant tenant = new Tenant();
    tenant.setId(TENANT);
    tenant.setSlug(SLUG);
    tenant.setName("Padaria Pão Quente");
    tenant.setStatus(TenantStatus.ACTIVE);
    when(tenants.findBySlug(SLUG)).thenReturn(Optional.of(tenant));
    when(tenants.findById(TENANT)).thenReturn(Optional.of(tenant));
    store = DeliveryStore.defaults(TENANT);
    store.setEnabled(true);
    store.setOpen(true);
    store.setWhatsapp("5511912345678");
    store.setSchedule(schedule(true));
    when(stores.findByTenantId(TENANT)).thenReturn(Optional.of(store));
    when(stores.nextOrderNumber(TENANT)).thenReturn(12L);
    when(stores.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(orders.save(any())).thenAnswer(inv -> inv.getArgument(0));
    product("bolo", "Bolo de cenoura", 80, 0, true);
    product("guarana", "Guaraná 2L", 10, 3, false);
  }

  private void product(String id, String description, double price, int stock, boolean preorder) {
    Product product = new Product();
    product.setId(id);
    product.setDescription(description);
    product.setPrice(price);
    product.setStockQuantity(Quantity.of(stock));
    product.setTenantId(TENANT);
    product.setActive(true);
    product.setDeliveryVisible(true);
    product.setPreorder(preorder);
    when(products.findById(id)).thenReturn(Optional.of(product));
  }

  private static DeliverySchedule schedule(boolean enabled) {
    return new DeliverySchedule(
        enabled,
        24,
        30,
        LocalTime.of(8, 0),
        LocalTime.of(18, 0),
        EnumSet.complementOf(EnumSet.of(DayOfWeek.SUNDAY)));
  }

  private static OrderRequest request(Instant scheduledFor, String couponCode, OrderLine... lines) {
    return new OrderRequest(
        "Ana Souza",
        "(11) 98888-7777",
        DeliveryFulfillment.PICKUP,
        null,
        DeliveryPaymentMethod.CASH,
        null,
        null,
        List.of(lines),
        couponCode,
        scheduledFor);
  }

  private static DeliveryOrder order(String id, Instant scheduledFor) {
    DeliveryOrder order = new DeliveryOrder();
    order.setId(id);
    order.setTenantId(TENANT);
    order.setStatus(DeliveryOrderStatus.ACCEPTED);
    order.setFulfillment(DeliveryFulfillment.PICKUP);
    order.setPaymentMethod(DeliveryPaymentMethod.CASH);
    order.setItems(List.of(new DeliveryOrderItem("bolo", "Bolo de cenoura", 80, 1, null)));
    order.setScheduledFor(scheduledFor);
    order.recalculate(0);
    return order;
  }

  @Test
  @DisplayName("Encomenda entra com a data e aceita produto sem estoque feito sob encomenda")
  void placesScheduledOrder() {
    PlacedOrder placed =
        useCase.placeOrder(
            SLUG,
            request(SATURDAY_AFTERNOON.plusSeconds(42), null, new OrderLine("bolo", 2, null)));

    assertThat(placed.order().getScheduledFor()).isEqualTo(SATURDAY_AFTERNOON);
    assertThat(placed.order().getStatus()).isEqualTo(DeliveryOrderStatus.RECEIVED);
    assertThat(placed.order().getTotal()).isEqualTo(160.0);
    assertThat(placed.whatsappUrl())
        .contains("Nova%20encomenda%20%2312")
        .contains("19%2F12")
        .contains("15%3A00");
  }

  @Test
  @DisplayName("Produto comum continua limitado ao estoque, mesmo com data marcada")
  void regularProductStillNeedsStock() {
    OrderRequest tooMany = request(SATURDAY_AFTERNOON, null, new OrderLine("guarana", 4, null));

    assertThatThrownBy(() -> useCase.placeOrder(SLUG, tooMany))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Temos só 3 de Guaraná 2L.");
    verify(orders, never()).save(any());
  }

  @Test
  @DisplayName("Produto sob encomenda sem estoque, pedido para agora, orienta a marcar a data")
  void preorderWithoutDateExplains() {
    OrderRequest now = request(null, null, new OrderLine("bolo", 1, null));

    assertThatThrownBy(() -> useCase.placeOrder(SLUG, now))
        .hasMessageContaining("Para encomendar, escolha o dia e o horário");
  }

  @Test
  @DisplayName("Loja fechada recusa pedido para agora e aceita encomenda")
  void closedStoreTakesScheduledOrders() {
    store.setOpen(false);
    OrderRequest now = request(null, null, new OrderLine("guarana", 1, null));

    assertThatThrownBy(() -> useCase.placeOrder(SLUG, now)).hasMessageContaining("fechada");
    assertThat(
            useCase
                .placeOrder(
                    SLUG, request(SATURDAY_AFTERNOON, null, new OrderLine("guarana", 1, null)))
                .order()
                .isScheduled())
        .isTrue();
  }

  @Test
  @DisplayName("Com encomendas desligadas, data marcada e venda sem estoque são recusadas")
  void disabledScheduleRefuses() {
    store.setSchedule(schedule(false));
    OrderRequest scheduled = request(SATURDAY_AFTERNOON, null, new OrderLine("guarana", 1, null));
    OrderRequest now = request(null, null, new OrderLine("bolo", 1, null));

    assertThatThrownBy(() -> useCase.placeOrder(SLUG, scheduled))
        .hasMessageContaining("não aceita encomendas");
    assertThatThrownBy(() -> useCase.placeOrder(SLUG, now))
        .hasMessage("Temos só 0 de Bolo de cenoura.");
  }

  @Test
  @DisplayName("Cupom pode ser conferido com produto sob encomenda sem estoque")
  void quotesCouponForPreorder() {
    DeliveryCoupon coupon = new DeliveryCoupon();
    coupon.setId("c1");
    coupon.setTenantId(TENANT);
    coupon.setCode("FESTA");
    coupon.setKind(CouponKind.PERCENT);
    coupon.setValue(10);
    coupon.setActive(true);
    when(coupons.findByCode(TENANT, "FESTA")).thenReturn(Optional.of(coupon));

    assertThat(
            useCase.quoteCoupon(SLUG, "festa", List.of(new OrderLine("bolo", 1, null))).discount())
        .isEqualTo(8.0);
  }

  @Test
  @DisplayName("Concluir a encomenda lança a venda sem travar no estoque")
  void completesWithoutStockValidation() {
    assertThat(completedSale(order("o1", SATURDAY_AFTERNOON)).isSkipStockValidation()).isTrue();
    assertThat(completedSale(order("o2", null)).isSkipStockValidation()).isFalse();
  }

  @Test
  @DisplayName("A venda sai com o preço combinado no pedido, não com o preço do cadastro no dia")
  void completesWithAgreedPrice() {
    product("bolo", "Bolo de cenoura", 95, 0, true);

    Sale sale = completedSale(order("o1", SATURDAY_AFTERNOON));

    assertThat(sale.isAgreedPrices()).isTrue();
    assertThat(sale.getItems().get(0).getUnitPrice()).isEqualTo(80.0);
    assertThat(sale.getPayments().get(0).getAmount()).isEqualTo(80.0);
  }

  private Sale completedSale(DeliveryOrder order) {
    when(orders.findByIdAndTenantId(order.getId(), TENANT)).thenReturn(Optional.of(order));
    when(orders.changeStatus(
            order.getId(), TENANT, DeliveryOrderStatus.ACCEPTED, DeliveryOrderStatus.COMPLETED))
        .thenReturn(true);
    Sale created = new Sale();
    created.setId("venda-" + order.getId());
    when(sales.createSale(any(), eq(order.getId()), eq(TENANT))).thenReturn(created);

    useCase.complete(order.getId(), PaymentMethod.CASH, order.getId(), TENANT);

    ArgumentCaptor<Sale> sale = ArgumentCaptor.forClass(Sale.class);
    verify(sales).createSale(sale.capture(), eq(order.getId()), eq(TENANT));
    return sale.getValue();
  }

  @Test
  @DisplayName("A lista junta encomendas em aberto que ficaram fora dos pedidos recentes")
  void listsOlderScheduledOrders() {
    DeliveryOrder recent = order("o1", SATURDAY_AFTERNOON);
    DeliveryOrder older = order("o2", SATURDAY_AFTERNOON);
    when(orders.findRecent(eq(TENANT), any(), anyInt())).thenReturn(List.of(recent));
    when(orders.findOpenScheduled(eq(TENANT), anyInt())).thenReturn(List.of(recent, older));

    assertThat(useCase.listOrders(TENANT, null)).containsExactly(recent, older);
    assertThat(useCase.listOrders(TENANT, DeliveryOrderStatus.ACCEPTED)).containsExactly(recent);
  }

  @Test
  @DisplayName("Salvar a configuração valida as encomendas e, sem elas no pedido, mantém as atuais")
  void savesSchedule() {
    DeliveryStore changes = DeliveryStore.defaults(TENANT);
    changes.setWhatsapp("11912345678");

    assertThat(
            useCase
                .updateSettings(TENANT, changes, Role.TENANT_ADMIN)
                .store()
                .getSchedule()
                .enabled())
        .isTrue();

    changes.setSchedule(
        new DeliverySchedule(
            true, 24, 30, LocalTime.of(18, 0), LocalTime.of(8, 0), EnumSet.allOf(DayOfWeek.class)));
    assertThatThrownBy(() -> useCase.updateSettings(TENANT, changes, Role.TENANT_ADMIN))
        .hasMessageContaining("horário final");

    changes.setSchedule(schedule(false));
    assertThat(
            useCase
                .updateSettings(TENANT, changes, Role.TENANT_ADMIN)
                .store()
                .getSchedule()
                .enabled())
        .isFalse();
  }
}
