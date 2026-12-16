package com.binitech.pdv.config;

import com.binitech.pdv.adapters.outbound.persistence.document.ApprovalDocument;
import com.binitech.pdv.adapters.outbound.persistence.document.ManagerPinDocument;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@Configuration
public class ApprovalIndexConfiguration {
  private static final String TENANT_ID = "tenantId";

  @Bean
  ApplicationRunner ensureApprovalIndexes(MongoTemplate mongo) {
    return arguments -> {
      mongo
          .indexOps(ApprovalDocument.class)
          .createIndex(
              new Index()
                  .on(TENANT_ID, Sort.Direction.ASC)
                  .on("createdAt", Sort.Direction.DESC)
                  .named("tenant_created"));
      mongo
          .indexOps(ManagerPinDocument.class)
          .createIndex(new Index().on(TENANT_ID, Sort.Direction.ASC).named("tenant"));
    };
  }
}
