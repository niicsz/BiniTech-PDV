package com.binitech.pdv.adapters.outbound.persistence.document;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "approvals")
public class ApprovalDocument {

  @Id private String id;
  private String tenantId;
  private String action;
  private String operatorId;
  private String operatorName;
  private String managerId;
  private String managerName;
  private double total;
  private double discount;
  private String description;
  private Instant createdAt;
  private Instant expiresAt;
  private Instant usedAt;
  private String saleId;
  private String customerName;
  private String targetSaleId;
}
