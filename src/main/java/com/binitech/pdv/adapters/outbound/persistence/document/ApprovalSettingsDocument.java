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
@Document(collection = "approval_settings")
public class ApprovalSettingsDocument {

  @Id private String tenantId;
  private boolean enabled;
  private int discountLimitPercent;
  private boolean guardRemoval;
  private boolean reviewOffline;
  private Boolean guardCredit;
  private Instant updatedAt;
}
