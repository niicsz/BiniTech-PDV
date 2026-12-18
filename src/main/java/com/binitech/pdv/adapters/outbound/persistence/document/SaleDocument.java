package com.binitech.pdv.adapters.outbound.persistence.document;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "sales")
@CompoundIndexes({
  @CompoundIndex(name = "idx_userId_timestamp", def = "{'userId': 1, 'timestamp': -1}"),
  @CompoundIndex(name = "idx_userId_paid", def = "{'userId': 1, 'paid': 1}"),
  @CompoundIndex(name = "idx_paid_method", def = "{'paid': 1, 'payments.method': 1}"),
  @CompoundIndex(name = "idx_tenantId_timestamp", def = "{'tenantId': 1, 'timestamp': -1}"),
  @CompoundIndex(name = "idx_tenantId_paid", def = "{'tenantId': 1, 'paid': 1}"),
  @CompoundIndex(name = "idx_returns_fiscalPending", def = "{'returns.fiscalPending': 1}")
})
public class SaleDocument {

  @Id private String id;

  private List<SaleItemDocument> items;
  private List<PaymentDocument> payments;
  private double totalAmount;
  private double totalCost;
  private double totalPaid;
  private double change;

  @Indexed private LocalDateTime timestamp;

  private String userId;
  private String tenantId;
  private String customerName;
  private String customerPhone;
  private String customerCpf;
  private String customerId;
  private boolean fiscalPending;
  private boolean paid;
  private List<SaleReturnDocument> returns;
  private double returnedAmount;
  private double returnedCost;
  private String status;
  private Integer returnsVersion;
  private double itemsTotal;
  private double discount;
  private double promotionDiscount;
  private double surcharge;
  private String cashSessionId;
  private String preSaleId;
  private String clientSaleId;
  private boolean offline;
  private String approvalId;
  private String approvedBy;
  private String creditApprovalId;
  private String creditApprovedBy;
  private CreditPayment creditPayment;
  private List<CreditPayment> creditPayments;
  private int creditVersion;
  private String reviewReason;
  private String channel;
  private String reviewedBy;
  private Instant reviewedAt;

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class CreditPayment {
    private double amount;
    private String method;
    private LocalDateTime receivedAt;
    private String receivedBy;
    private String receivedByName;
    private String cashSessionId;
    private String requestId;
  }
}
