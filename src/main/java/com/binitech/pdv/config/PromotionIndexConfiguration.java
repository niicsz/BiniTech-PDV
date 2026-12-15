package com.binitech.pdv.config;

import com.binitech.pdv.adapters.outbound.persistence.document.PromotionDocument;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@Configuration
public class PromotionIndexConfiguration {
  @Bean
  ApplicationRunner ensurePromotionIndex(MongoTemplate mongo) {
    return arguments ->
        mongo
            .indexOps(PromotionDocument.class)
            .createIndex(
                new Index()
                    .on("tenantId", Sort.Direction.ASC)
                    .on("createdAt", Sort.Direction.DESC)
                    .named("tenant_created"));
  }
}
