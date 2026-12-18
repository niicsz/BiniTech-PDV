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
@Document(collection = "pos_settings")
public class PosSettingsDocument {

  @Id private String tenantId;
  private String receiptPrint;
  private List<String> paymentMethods;
  private Double serviceFeePercent;
  private Instant updatedAt;
}
