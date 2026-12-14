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

import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.CouponQuote;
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
import com.binitech.pdv.domain.DeliveryAddress;
import com.binitech.pdv.domain.DeliveryCoupon;
import com.binitech.pdv.domain.DeliveryOrder;
import com.binitech.pdv.domain.DeliveryOrderItem;
import com.binitech.pdv.domain.DeliveryStore;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.utils.enums.CouponKind;
import com.binitech.pdv.utils.enums.DeliveryFulfillment;
import com.binitech.pdv.utils.enums.DeliveryOrderStatus;
import com.binitech.pdv.utils.enums.DeliveryPaymentMethod;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.Role;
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

class DeliveryCouponFlowTest {

  private static final String TENANT = "tenant-1";
  private static final String SLUG = "mercadinho";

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
              Clock.fixed(Instant.parse("2026-12-11T15:00:00Z"), ZoneOffset.UTC),
              coupons),
          stores,
          orders,
          tenants,
          products,
          sales,
          pix);

  @BeforeEach
  void setUp() {
    Tenant tenant = new Tenant();
    tenant.setId(TENANT);
    tenant.setSlug(SLUG);
    tenant.setName("Mercadinho Bom Preço");
    tenant.setStatus(TenantStatus.ACTIVE);
    when(tenants.findBySlug(SLUG)).thenReturn(Optional.of(tenant));
    when(tenants.findById(TENANT)).thenReturn(Optional.of(tenant));
    DeliveryStore store = DeliveryStore.defaults(TENANT);
    store.setEnabled(true);
    store.setOpen(true);
    store.setWhatsapp("5511912345678");
    store.setDeliveryFee(5);
    store.setMinimumOrder(15);
    when(stores.findByTenantId(TENANT)).thenReturn(Optional.of(store));
    when(stores.nextOrderNumber(TENANT)).thenReturn(7L);
    when(orders.save(any())).thenAnswer(inv -> inv.getArgument(0));
    Product coca = new Product();
    coca.setId("coca");
    coca.setDescription("Coca-Cola 2L");
    coca.setPrice(12.5);
    coca.setStockQuantity(Quantity.of(10));
    coca.setTenantId(TENANT);
    coca.setActive(true);
    coca.setDeliveryVisible(true);
    when(products.findById("coca")).thenReturn(Optional.of(coca));
  }

  private static DeliveryCoupon coupon(CouponKind kind, double value) {
    DeliveryCoupon coupon = new DeliveryCoupon();
    coupon.setId("c1");
    coupon.setTenantId(TENANT);
    coupon.setCode("BEMVINDO");
    coupon.setKind(kind);
    coupon.setValue(value);
    coupon.setActive(true);
    return coupon;
  }

  private static OrderRequest request(String couponCode) {
    return new OrderRequest(
        "Ana Souza",
        "(11) 98888-7777",
        DeliveryFulfillment.DELIVERY,
        new DeliveryAddress("Rua das Flores", "120", null, "Centro", null),
        DeliveryPaymentMethod.CASH,
        null,
        null,
        List.of(new OrderLine("coca", 2, null)),
        couponCode,
        null);
  }

  @Test
  @DisplayName("Cupom no pedido desconta dos produtos, mantém a taxa e registra o uso")
  void appliesCouponToOrder() {
    when(coupons.findByCode(TENANT, "BEMVINDO"))
        .thenReturn(Optional.of(coupon(CouponKind.PERCENT, 10)));
    when(coupons.registerUse("c1", TENANT)).thenReturn(true);

    PlacedOrder placed = useCase.placeOrder(SLUG, request(" bemvindo "));

    DeliveryOrder order = placed.order();
    assertThat(order.getSubtotal()).isEqualTo(25.0);
    assertThat(order.getCouponCode()).isEqualTo("BEMVINDO");
    assertThat(order.getDiscount()).isEqualTo(2.5);
    assertThat(order.getTotal()).isEqualTo(27.5);
    assertThat(placed.whatsappUrl()).contains("Cupom%20BEMVINDO");
    verify(coupons).registerUse("c1", TENANT);
  }

  @Test
  @DisplayName("Cupom que esgota na hora não deixa o pedido entrar com desconto")
  void exhaustedCouponBlocksOrder() {
    when(coupons.findByCode(TENANT, "BEMVINDO"))
        .thenReturn(Optional.of(coupon(CouponKind.FIXED, 5)));
    when(coupons.registerUse("c1", TENANT)).thenReturn(false);
    OrderRequest withCoupon = request("BEMVINDO");

    assertThatThrownBy(() -> useCase.placeOrder(SLUG, withCoupon))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("esgotar");
    verify(orders, never()).save(any());
  }

  @Test
  @DisplayName("Se o pedido não for salvo, o uso do cupom é devolvido")
  void releasesUseWhenSaveFails() {
    when(coupons.findByCode(TENANT, "BEMVINDO"))
        .thenReturn(Optional.of(coupon(CouponKind.FIXED, 5)));
    when(coupons.registerUse("c1", TENANT)).thenReturn(true);
    when(orders.save(any())).thenThrow(new IllegalStateException("banco fora"));
    OrderRequest withCoupon = request("BEMVINDO");

    assertThatThrownBy(() -> useCase.placeOrder(SLUG, withCoupon))
        .isInstanceOf(IllegalStateException.class);
    verify(coupons).releaseUse("c1", TENANT);
  }

  @Test
  @DisplayName("Código inexistente avisa que o cupom não foi encontrado")
  void unknownCoupon() {
    when(coupons.findByCode(anyString(), anyString())).thenReturn(Optional.empty());
    OrderRequest withCoupon = request("NAOEXISTE");

    assertThatThrownBy(() -> useCase.placeOrder(SLUG, withCoupon))
        .hasMessageContaining("Cupom não encontrado");
  }

  @Test
  @DisplayName("Conferir o cupom calcula o desconto com os preços do cadastro, não do cliente")
  void quotesWithServerPrices() {
    when(coupons.findByCode(TENANT, "BEMVINDO"))
        .thenReturn(Optional.of(coupon(CouponKind.PERCENT, 10)));

    CouponQuote quote =
        useCase.quoteCoupon(SLUG, "bemvindo", List.of(new OrderLine("coca", 2, null)));

    assertThat(quote.subtotal()).isEqualTo(25.0);
    assertThat(quote.discount()).isEqualTo(2.5);
    assertThat(quote.description()).isEqualTo("10% de desconto");
    verify(coupons, never()).registerUse(anyString(), anyString());
  }

  @Test
  @DisplayName("Concluir o pedido lança a venda com o desconto do cupom")
  void completeCarriesDiscount() {
    DeliveryOrder order = new DeliveryOrder();
    order.setId("o1");
    order.setTenantId(TENANT);
    order.setStatus(DeliveryOrderStatus.DISPATCHED);
    order.setFulfillment(DeliveryFulfillment.DELIVERY);
    order.setPaymentMethod(DeliveryPaymentMethod.CASH);
    order.setItems(List.of(new DeliveryOrderItem("coca", "Coca-Cola 2L", 12.5, 2, null)));
    order.recalculate(5);
    order.applyCoupon("BEMVINDO", 2.5);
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
    assertThat(sale.getValue().getDiscount()).isEqualTo(2.5);
    assertThat(sale.getValue().getPayments().get(0).getAmount()).isEqualTo(22.5);
  }

  @Test
  @DisplayName("Só o administrador cria cupom, e o código não pode repetir na loja")
  void saveRules() {
    DeliveryCoupon changes = coupon(CouponKind.PERCENT, 10);
    changes.setCode("natal");
    assertThatThrownBy(() -> useCase.saveCoupon(TENANT, null, changes, Role.OPERATOR))
        .isInstanceOf(PermissionDeniedException.class);

    DeliveryCoupon existing = coupon(CouponKind.FIXED, 5);
    existing.setId("outro");
    existing.setCode("NATAL");
    when(coupons.findByCode(TENANT, "NATAL")).thenReturn(Optional.of(existing));
    assertThatThrownBy(() -> useCase.saveCoupon(TENANT, null, changes, Role.TENANT_ADMIN))
        .hasMessageContaining("Já existe");

    when(coupons.findByCode(TENANT, "NATAL")).thenReturn(Optional.empty());
    when(coupons.save(any())).thenAnswer(inv -> inv.getArgument(0));
    DeliveryCoupon saved = useCase.saveCoupon(TENANT, null, changes, Role.TENANT_ADMIN);
    assertThat(saved.getCode()).isEqualTo("NATAL");
    assertThat(saved.getTenantId()).isEqualTo(TENANT);
    assertThat(saved.getId()).isNotBlank();
    assertThat(saved.getUses()).isZero();
  }
}
