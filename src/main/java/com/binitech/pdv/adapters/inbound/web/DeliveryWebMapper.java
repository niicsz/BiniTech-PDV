package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.model.CouponQuoteDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryAddressDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryCouponDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryFulfillmentDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryOrderDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryOrderItemDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryOrderStatusDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryPaymentMethodDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryScheduleDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.DeliverySettingsDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PlaceDeliveryOrderDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PlaceDeliveryOrderItemDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PlacedDeliveryOrderDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ProductUnitDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PublicDeliveryPixDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PublicDeliveryProductDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PublicDeliveryStoreDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SaveDeliveryCouponDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.UpdateDeliverySettingsDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.WeekDayDTO;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.CouponQuote;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.OrderLine;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.OrderRequest;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.PlacedOrder;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.PublicStore;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.StoreView;
import com.binitech.pdv.domain.DeliveryAddress;
import com.binitech.pdv.domain.DeliveryCoupon;
import com.binitech.pdv.domain.DeliveryOrder;
import com.binitech.pdv.domain.DeliveryOrderItem;
import com.binitech.pdv.domain.DeliverySchedule;
import com.binitech.pdv.domain.DeliveryStore;
import com.binitech.pdv.domain.PixCharge;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.utils.enums.CouponKind;
import com.binitech.pdv.utils.enums.DeliveryFulfillment;
import com.binitech.pdv.utils.enums.DeliveryOrderStatus;
import com.binitech.pdv.utils.enums.DeliveryPaymentMethod;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class DeliveryWebMapper {

  private static final int MAX_QUANTITY = 99;

  private final ImageUrlResolver images;

  public DeliveryWebMapper(ImageUrlResolver images) {
    this.images = images;
  }

  public DeliverySettingsDTO toDto(StoreView view) {
    DeliveryStore store = view.store();
    return new DeliverySettingsDTO()
        .enabled(store.isEnabled())
        .open(store.isOpen())
        .slug(view.tenant().getSlug())
        .storeName(view.tenant().getName())
        .whatsapp(store.getWhatsapp())
        .message(store.getMessage())
        .deliveryFee(store.getDeliveryFee())
        .minimumOrder(store.getMinimumOrder())
        .estimatedMinutes(store.getEstimatedMinutes())
        .deliveryAvailable(store.isDeliveryAvailable())
        .pickupAvailable(store.isPickupAvailable())
        .pickupAddress(store.getPickupAddress())
        .acceptedPayments(payments(store.getAcceptedPayments()))
        .pixKey(store.getPixKey())
        .schedule(toDto(store.getSchedule()))
        .logoUrl(images.urlOf(store.getLogoKey()))
        .coverUrl(images.urlOf(store.getCoverKey()));
  }

  public DeliveryStore toDomain(UpdateDeliverySettingsDTO dto) {
    DeliveryStore store = new DeliveryStore();
    store.setEnabled(Boolean.TRUE.equals(dto.getEnabled()));
    store.setOpen(Boolean.TRUE.equals(dto.getOpen()));
    store.setWhatsapp(dto.getWhatsapp());
    store.setMessage(dto.getMessage());
    store.setDeliveryFee(dto.getDeliveryFee() == null ? 0 : dto.getDeliveryFee());
    store.setMinimumOrder(dto.getMinimumOrder() == null ? 0 : dto.getMinimumOrder());
    store.setEstimatedMinutes(dto.getEstimatedMinutes() == null ? 40 : dto.getEstimatedMinutes());
    store.setDeliveryAvailable(Boolean.TRUE.equals(dto.getDeliveryAvailable()));
    store.setPickupAvailable(Boolean.TRUE.equals(dto.getPickupAvailable()));
    store.setPickupAddress(dto.getPickupAddress());
    EnumSet<DeliveryPaymentMethod> methods = EnumSet.noneOf(DeliveryPaymentMethod.class);
    if (dto.getAcceptedPayments() != null) {
      dto.getAcceptedPayments()
          .forEach(m -> methods.add(DeliveryPaymentMethod.valueOf(m.getValue())));
    }
    store.setAcceptedPayments(methods);
    store.setPixKey(dto.getPixKey());
    store.setSchedule(schedule(dto.getSchedule()));
    return store;
  }

  public DeliveryOrderDTO toDto(DeliveryOrder order) {
    return new DeliveryOrderDTO()
        .id(order.getId())
        .number(order.getNumber())
        .status(DeliveryOrderStatusDTO.fromValue(order.getStatus().name()))
        .fulfillment(DeliveryFulfillmentDTO.fromValue(order.getFulfillment().name()))
        .customerName(order.getCustomerName())
        .customerPhone(order.getCustomerPhone())
        .address(toDto(order.getAddress()))
        .items(items(order.getItems()))
        .subtotal(order.getSubtotal())
        .couponCode(order.getCouponCode())
        .discount(order.getDiscount())
        .deliveryFee(order.getDeliveryFee())
        .total(order.getTotal())
        .paymentMethod(DeliveryPaymentMethodDTO.fromValue(order.getPaymentMethod().name()))
        .changeFor(order.getChangeFor())
        .notes(order.getNotes())
        .saleId(order.getSaleId())
        .paidAt(time(order.getPaidAt()))
        .scheduledFor(time(order.getScheduledFor()))
        .createdAt(time(order.getCreatedAt()))
        .updatedAt(time(order.getUpdatedAt()));
  }

  public List<DeliveryOrderDTO> toOrderDtos(List<DeliveryOrder> orders) {
    return orders.stream().map(this::toDto).toList();
  }

  public PublicDeliveryStoreDTO toDto(PublicStore view) {
    DeliveryStore store = view.store();
    return new PublicDeliveryStoreDTO()
        .slug(view.tenant().getSlug())
        .name(view.tenant().getName())
        .logoUrl(images.urlOf(store.getLogoKey()))
        .coverUrl(images.urlOf(store.getCoverKey()))
        .open(store.isOpen())
        .message(store.getMessage())
        .deliveryFee(store.getDeliveryFee())
        .minimumOrder(store.getMinimumOrder())
        .estimatedMinutes(store.getEstimatedMinutes())
        .deliveryAvailable(store.isDeliveryAvailable())
        .pickupAvailable(store.isPickupAvailable())
        .pickupAddress(store.getPickupAddress())
        .acceptedPayments(payments(store.getAcceptedPayments()))
        .pixIntegrated(view.pixIntegrated())
        .schedule(store.getSchedule().enabled() ? toDto(store.getSchedule()) : null)
        .products(
            view.products().stream()
                .map(product -> toPublicProduct(product, store.getSchedule().enabled()))
                .toList())
        .promotions(view.promotions().stream().map(PromotionWebMapper::toDto).toList());
  }

  public PlacedDeliveryOrderDTO toDto(PlacedOrder placed) {
    DeliveryOrder order = placed.order();
    return new PlacedDeliveryOrderDTO()
        .id(order.getId())
        .number(order.getNumber())
        .status(DeliveryOrderStatusDTO.fromValue(order.getStatus().name()))
        .fulfillment(DeliveryFulfillmentDTO.fromValue(order.getFulfillment().name()))
        .items(items(order.getItems()))
        .subtotal(order.getSubtotal())
        .couponCode(order.getCouponCode())
        .discount(order.getDiscount())
        .deliveryFee(order.getDeliveryFee())
        .total(order.getTotal())
        .paymentMethod(DeliveryPaymentMethodDTO.fromValue(order.getPaymentMethod().name()))
        .pixKey(
            order.getPaymentMethod() == DeliveryPaymentMethod.PIX && !order.isPaid()
                ? placed.store().getPixKey()
                : null)
        .paid(order.isPaid())
        .pix(toDto(placed.pix()))
        .whatsappUrl(placed.whatsappUrl())
        .scheduledFor(time(order.getScheduledFor()))
        .createdAt(time(order.getCreatedAt()));
  }

  private static PublicDeliveryPixDTO toDto(PixCharge charge) {
    if (charge == null) {
      return null;
    }
    return new PublicDeliveryPixDTO()
        .qrCode(charge.getQrCode())
        .qrCodeBase64(charge.getQrCodeBase64())
        .expiresAt(
            charge.getExpiresAt() == null
                ? null
                : charge.getExpiresAt().atZone(ZoneId.systemDefault()).toOffsetDateTime());
  }

  public OrderRequest toRequest(PlaceDeliveryOrderDTO dto) {
    DeliveryAddressDTO address = dto.getAddress();
    return new OrderRequest(
        dto.getCustomerName(),
        dto.getCustomerPhone(),
        dto.getFulfillment() == null
            ? null
            : DeliveryFulfillment.valueOf(dto.getFulfillment().getValue()),
        address == null
            ? null
            : new DeliveryAddress(
                address.getStreet(),
                address.getNumber(),
                address.getComplement(),
                address.getDistrict(),
                address.getReference()),
        dto.getPaymentMethod() == null
            ? null
            : DeliveryPaymentMethod.valueOf(dto.getPaymentMethod().getValue()),
        dto.getChangeFor(),
        dto.getNotes(),
        lines(dto.getItems()),
        dto.getCouponCode(),
        dto.getScheduledFor() == null ? null : dto.getScheduledFor().toInstant());
  }

  public static List<OrderLine> lines(List<PlaceDeliveryOrderItemDTO> items) {
    if (items == null) {
      return List.of();
    }
    return items.stream()
        .map(i -> new OrderLine(i.getProductId(), quantityOf(i.getQuantity()), i.getNotes()))
        .toList();
  }

  private static int quantityOf(Integer quantity) {
    return quantity == null ? 0 : quantity;
  }

  public DeliveryOrderStatus toStatus(DeliveryOrderStatusDTO dto) {
    return dto == null ? null : DeliveryOrderStatus.valueOf(dto.getValue());
  }

  private static DeliveryScheduleDTO toDto(DeliverySchedule schedule) {
    return new DeliveryScheduleDTO()
        .enabled(schedule.enabled())
        .minHours(schedule.minHours())
        .maxDays(schedule.maxDays())
        .opensAt(schedule.opensAt().toString())
        .closesAt(schedule.closesAt().toString())
        .days(
            schedule.days().stream()
                .sorted()
                .map(day -> WeekDayDTO.fromValue(day.name()))
                .toList());
  }

  private static DeliverySchedule schedule(DeliveryScheduleDTO dto) {
    if (dto == null) {
      return null;
    }
    EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
    dto.getDays().forEach(day -> days.add(DayOfWeek.valueOf(day.getValue())));
    return new DeliverySchedule(
        Boolean.TRUE.equals(dto.getEnabled()),
        dto.getMinHours(),
        dto.getMaxDays(),
        LocalTime.parse(dto.getOpensAt()),
        LocalTime.parse(dto.getClosesAt()),
        days);
  }

  private PublicDeliveryProductDTO toPublicProduct(Product product, boolean acceptsSchedule) {
    int stock = Math.max(0, product.getStockQuantity().intValue());
    return new PublicDeliveryProductDTO()
        .id(product.getId())
        .unit(ProductUnitDTO.fromValue(product.getUnit().name()))
        .description(product.getDescription())
        .category(
            product.getCategory() == null || product.getCategory().isBlank()
                ? "Outros"
                : product.getCategory().strip())
        .price(product.getPrice())
        .available(stock > 0)
        .maxQuantity(Math.min(stock, MAX_QUANTITY))
        .preorder(acceptsSchedule && product.acceptsPreorder())
        .imageUrl(images.urlOf(product.getImageKey()));
  }

  private static DeliveryAddressDTO toDto(DeliveryAddress address) {
    if (address == null) {
      return null;
    }
    return new DeliveryAddressDTO()
        .street(address.street())
        .number(address.number())
        .complement(address.complement())
        .district(address.district())
        .reference(address.reference());
  }

  private static List<DeliveryOrderItemDTO> items(List<DeliveryOrderItem> items) {
    return items.stream()
        .map(
            item ->
                new DeliveryOrderItemDTO()
                    .productId(item.productId())
                    .description(item.description())
                    .unitPrice(item.unitPrice())
                    .quantity(item.quantity())
                    .notes(item.notes())
                    .subtotal(item.subtotal())
                    .promotionDiscount(item.promotionDiscount())
                    .promotionName(item.promotionName()))
        .toList();
  }

  private static List<DeliveryPaymentMethodDTO> payments(
      Collection<DeliveryPaymentMethod> methods) {
    if (methods == null) {
      return List.of();
    }
    return methods.stream().map(m -> DeliveryPaymentMethodDTO.fromValue(m.name())).toList();
  }

  private static OffsetDateTime time(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }

  public DeliveryCouponDTO toDto(DeliveryCoupon coupon) {
    return new DeliveryCouponDTO()
        .id(coupon.getId())
        .code(coupon.getCode())
        .kind(DeliveryCouponDTO.KindEnum.fromValue(coupon.getKind().name()))
        .value(coupon.getValue())
        .minimumOrder(coupon.getMinimumOrder())
        .startsOn(coupon.getStartsOn())
        .endsOn(coupon.getEndsOn())
        .maxUses(coupon.getMaxUses())
        .uses(coupon.getUses())
        .active(coupon.isActive());
  }

  public DeliveryCoupon toDomain(SaveDeliveryCouponDTO dto) {
    DeliveryCoupon coupon = new DeliveryCoupon();
    coupon.setCode(dto.getCode());
    coupon.setKind(dto.getKind() == null ? null : CouponKind.valueOf(dto.getKind().getValue()));
    coupon.setValue(dto.getValue() == null ? 0 : dto.getValue());
    coupon.setMinimumOrder(dto.getMinimumOrder() == null ? 0 : dto.getMinimumOrder());
    coupon.setStartsOn(dto.getStartsOn());
    coupon.setEndsOn(dto.getEndsOn());
    coupon.setMaxUses(dto.getMaxUses());
    coupon.setActive(Boolean.TRUE.equals(dto.getActive()));
    return coupon;
  }

  public CouponQuoteDTO toDto(CouponQuote quote) {
    return new CouponQuoteDTO()
        .code(quote.code())
        .description(quote.description())
        .subtotal(quote.subtotal())
        .discount(quote.discount());
  }
}
