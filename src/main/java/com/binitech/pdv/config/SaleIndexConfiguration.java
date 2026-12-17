package com.binitech.pdv.config;

import com.binitech.pdv.adapters.outbound.persistence.document.SaleDocument;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexField;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;

@Configuration
public class SaleIndexConfiguration {

  private static final Logger log = LoggerFactory.getLogger(SaleIndexConfiguration.class);
  private static final String TENANT_ID = "tenantId";

  @Bean
  ApplicationRunner ensureSalePeriodIndex(MongoTemplate mongo) {
    return arguments -> {
      IndexOperations indexes = mongo.indexOps(SaleDocument.class);
      if (indexes.getIndexInfo().stream().anyMatch(SaleIndexConfiguration::coversTenantPeriod)) {
        return;
      }
      indexes.createIndex(
          new Index()
              .on(TENANT_ID, Sort.Direction.ASC)
              .on("timestamp", Sort.Direction.DESC)
              .named("idx_tenantId_timestamp"));
      log.info("Índice idx_tenantId_timestamp criado na coleção sales");
    };
  }

  @Bean
  ApplicationRunner ensureClientSaleIdIndex(MongoTemplate mongo) {
    return arguments ->
        mongo
            .indexOps(SaleDocument.class)
            .createIndex(
                new Index()
                    .on(TENANT_ID, Sort.Direction.ASC)
                    .on("clientSaleId", Sort.Direction.ASC)
                    .unique()
                    .partial(PartialIndexFilter.of(Criteria.where("clientSaleId").exists(true)))
                    .named("uniq_tenantId_clientSaleId"));
  }

  @Bean
  ApplicationRunner ensureSaleCustomerIndex(MongoTemplate mongo) {
    return arguments ->
        mongo
            .indexOps(SaleDocument.class)
            .createIndex(
                new Index()
                    .on(TENANT_ID, Sort.Direction.ASC)
                    .on("customerId", Sort.Direction.ASC)
                    .partial(PartialIndexFilter.of(Criteria.where("customerId").exists(true)))
                    .named("idx_tenantId_customerId"));
  }

  static boolean coversTenantPeriod(IndexInfo index) {
    List<String> keys = index.getIndexFields().stream().map(IndexField::getKey).toList();
    return keys.size() >= 2 && TENANT_ID.equals(keys.get(0)) && "timestamp".equals(keys.get(1));
  }
}
