package com.binitech.pdv.adapters.inbound.web.mapper;

import com.binitech.pdv.adapters.inbound.web.ImageUrlResolver;
import com.binitech.pdv.adapters.inbound.web.generated.model.*;
import com.binitech.pdv.domain.*;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.RefundMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", uses = ImageUrlResolver.class)
public interface WebMapper {

  @Mapping(target = "id", ignore = true)
  @Mapping(target = "active", ignore = true)
  @Mapping(target = "userId", ignore = true)
  @Mapping(target = "tenantId", ignore = true)
  @Mapping(target = "imageKey", ignore = true)
  Product toDomain(CreateProductDTO dto);

  @Mapping(target = "imageUrl", source = "imageKey", qualifiedByName = "imageUrl")
  ProductDTO toDto(Product product);

  List<ProductDTO> toProductDtoList(List<Product> products);

  @Mapping(target = "id", ignore = true)
  @Mapping(target = "totalAmount", ignore = true)
  @Mapping(target = "totalPaid", ignore = true)
  @Mapping(target = "change", ignore = true)
  @Mapping(target = "timestamp", source = "offlineAt")
  @Mapping(target = "offline", expression = "java(dto.getOfflineAt() != null)")
  @Mapping(target = "userId", ignore = true)
  @Mapping(target = "tenantId", ignore = true)
  @Mapping(target = "totalCost", ignore = true)
  @Mapping(target = "paid", ignore = true)
  @Mapping(target = "returns", ignore = true)
  @Mapping(target = "returnedAmount", ignore = true)
  @Mapping(target = "returnedCost", ignore = true)
  @Mapping(target = "status", ignore = true)
  @Mapping(target = "returnsVersion", ignore = true)
  @Mapping(target = "itemsTotal", ignore = true)
  @Mapping(target = "cashSessionId", ignore = true)
  @Mapping(target = "paymentConfirmed", ignore = true)
  @Mapping(target = "agreedPrices", ignore = true)
  @Mapping(target = "promotionDiscount", ignore = true)
  @Mapping(target = "pricedAt", ignore = true)
  @Mapping(target = "approvedBy", ignore = true)
  @Mapping(target = "creditApprovedBy", ignore = true)
  @Mapping(target = "creditPayment", ignore = true)
  @Mapping(target = "creditPayments", ignore = true)
  @Mapping(target = "creditVersion", ignore = true)
  @Mapping(target = "reviewReason", ignore = true)
  @Mapping(target = "reviewedBy", ignore = true)
  @Mapping(target = "reviewedAt", ignore = true)
  @Mapping(target = "channel", ignore = true)
  Sale toDomain(CreateSaleDTO dto);

  @Mapping(target = "productDescription", ignore = true)
  @Mapping(target = "subtotal", ignore = true)
  @Mapping(target = "costPrice", ignore = true)
  @Mapping(target = "discount", ignore = true)
  @Mapping(target = "surcharge", ignore = true)
  @Mapping(target = "regularPrice", ignore = true)
  @Mapping(target = "promotionName", ignore = true)
  SaleItem toDomain(CreateSaleItemDTO dto);

  @Mapping(target = "creditPayments", expression = "java(creditPaymentDtos(sale.creditReceipts()))")
  SaleDTO toDto(Sale sale);

  List<CreditPaymentDTO> creditPaymentDtos(List<CreditPayment> payments);

  SaleItemDTO toDto(SaleItem item);

  List<SaleDTO> toSaleDtoList(List<Sale> sales);

  List<ProductSalesSummaryDTO> toProductSalesSummaryDtoList(List<ProductSalesSummary> summaries);

  SaleReturnDTO toDto(SaleReturn saleReturn);

  default SaleReturnRequest toDomain(CreateSaleReturnDTO dto) {
    Map<String, BigDecimal> quantities = new LinkedHashMap<>();
    for (CreateSaleItemDTO item : dto.getItems()) {
      quantities.merge(item.getProductId(), item.getQuantity(), BigDecimal::add);
    }
    return new SaleReturnRequest(
        quantities,
        RefundMethod.valueOf(dto.getRefundMethod().name()),
        dto.getReason(),
        !Boolean.FALSE.equals(dto.getRestock()),
        dto.getCustomerId());
  }

  default Payment toDomain(PaymentDTO dto) {
    if (dto == null) return null;
    Payment payment = new Payment();
    payment.setAmount(dto.getAmount());
    if (dto.getMethod() != null) {
      payment.setMethod(PaymentMethod.valueOf(dto.getMethod().name()));
    }
    return payment;
  }

  default PaymentDTO toDto(Payment payment) {
    if (payment == null) return null;
    PaymentDTO dto = new PaymentDTO();
    dto.setAmount(payment.getAmount());
    if (payment.getMethod() != null) {
      dto.setMethod(PaymentMethodEnum.fromValue(payment.getMethod().name()));
    }
    return dto;
  }

  default OffsetDateTime map(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }

  default OffsetDateTime map(LocalDateTime localDateTime) {
    if (localDateTime == null) return null;
    return localDateTime.atZone(ZoneId.systemDefault()).toOffsetDateTime();
  }

  default LocalDateTime map(OffsetDateTime offsetDateTime) {
    if (offsetDateTime == null) return null;
    return offsetDateTime.atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
  }
}
