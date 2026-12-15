package com.binitech.pdv.adapters.outbound.persistence.document;

import java.time.Instant;
import java.util.List;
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
@Document(collection = "promotions")
public class PromotionDocument {

  @Id private String id;
  private String tenantId;
  private String name;
  private String kind;
  private List<String> productIds;
  private double price;
  private int percent;
  private int buyQuantity;
  private int payQuantity;
  private Instant startsAt;
  private Instant endsAt;
  private List<String> weekdays;
  private boolean active;
  private Instant createdAt;
  private Instant updatedAt;
}
