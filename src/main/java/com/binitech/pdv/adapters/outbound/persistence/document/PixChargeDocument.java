package com.binitech.pdv.adapters.outbound.persistence.document;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "pix_charges")
public class PixChargeDocument {

  @Id private String id;
  private String tenantId;
  private String userId;
  private String provider;
  private String providerPaymentId;
  private double amount;
  private String status;
  private String qrCode;
  private String qrCodeBase64;
  private LocalDateTime createdAt;
  private LocalDateTime expiresAt;
  private LocalDateTime lastCheckedAt;
  private LocalDateTime paidAt;
  private String saleId;
  private String deliveryOrderId;
  private String failureReason;
  private SaleRequest saleRequest;

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class SaleRequest {
    private List<Item> items;
    private List<PaymentDocument> payments;
    private String customerName;
    private String customerPhone;
    private String customerCpf;
    private String customerId;
    private double discount;
    private double surcharge;
    private boolean skipStockValidation;
    private String preSaleId;
    private String approvalId;
    private String approvedBy;
    private String creditApprovalId;
    private String creditApprovedBy;
  }

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Item {
    private String productId;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal quantity;
  }
}
