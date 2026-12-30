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
@Document(collection = "store_credits")
public class StoreCreditDocument {

  @Id private String id;

  private String tenantId;
  private long balanceCents;
  private List<Entry> entries;

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Entry {
    private String entryId;
    private String type;
    private long amountCents;
    private String saleId;
    private String reason;
    private Instant at;
    private String userId;
    private String username;
  }
}
