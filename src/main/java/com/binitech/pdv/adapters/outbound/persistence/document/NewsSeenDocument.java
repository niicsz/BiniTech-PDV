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
@Document(collection = "news_seen")
public class NewsSeenDocument {

  @Id private String userId;
  private String tenantId;
  private LocalDate seenUpTo;
  private Instant updatedAt;
}
