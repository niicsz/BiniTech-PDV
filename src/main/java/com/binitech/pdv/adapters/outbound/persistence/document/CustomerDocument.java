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
@Document(collection = "customers")
public class CustomerDocument {

  @Id private String id;

  private String tenantId;
  private String name;
  private String searchName;
  private String phone;
  private String document;
  private String notes;
  private Instant createdAt;
  private Instant updatedAt;
}
