package com.binitech.pdv.adapters.outbound.persistence.document;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "manager_pins")
public class ManagerPinDocument {

  @Id private String userId;
  private String tenantId;
  @ToString.Exclude private String hash;
  private int failures;
  private Instant failuresExpireAt;
  private Instant updatedAt;
}
