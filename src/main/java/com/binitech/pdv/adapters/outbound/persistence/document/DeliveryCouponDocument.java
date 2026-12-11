package com.binitech.pdv.adapters.outbound.persistence.document;

import java.time.Instant;
import java.time.LocalDate;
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
@Document(collection = "delivery_coupons")
public class DeliveryCouponDocument {

  @Id private String id;
  private String tenantId;
  private String code;
  private String kind;
  private double value;
  private double minimumOrder;
  private LocalDate startsOn;
  private LocalDate endsOn;
  private Integer maxUses;
  private int uses;
  private boolean active;
  private Instant createdAt;
}
