package com.binitech.pdv.adapters.outbound.persistence.document;

import java.time.LocalDateTime;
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
@Document(collection = "scale_settings")
public class ScaleSettingsDocument {

  @Id private String tenantId;
  private boolean enabled;
  private int codeLength;
  private String valueType;
  private LocalDateTime updatedAt;
}
