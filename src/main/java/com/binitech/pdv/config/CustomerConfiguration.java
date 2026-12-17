package com.binitech.pdv.config;

import com.binitech.pdv.adapters.outbound.persistence.document.CustomerDocument;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.application.usecases.CustomerBackfill;
import com.binitech.pdv.application.usecases.CustomerDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@Configuration
public class CustomerConfiguration {

  private static final Logger log = LoggerFactory.getLogger(CustomerConfiguration.class);
  private static final String TENANT_ID = "tenantId";

  @Bean
  ApplicationRunner ensureCustomerIndexes(MongoTemplate mongo) {
    return arguments -> {
      mongo
          .indexOps(CustomerDocument.class)
          .createIndex(
              new Index()
                  .on(TENANT_ID, Sort.Direction.ASC)
                  .on("searchName", Sort.Direction.ASC)
                  .named("tenant_name"));
      mongo
          .indexOps(CustomerDocument.class)
          .createIndex(
              new Index()
                  .on(TENANT_ID, Sort.Direction.ASC)
                  .on("phone", Sort.Direction.ASC)
                  .named("tenant_phone"));
    };
  }

  @Bean
  ApplicationListener<ApplicationReadyEvent> customerBackfill(
      SaleRepositoryPort sales, CustomerDirectory directory) {
    return event -> Thread.ofVirtual().name("clientes-do-fiado").start(() -> run(sales, directory));
  }

  private static void run(SaleRepositoryPort sales, CustomerDirectory directory) {
    try {
      new CustomerBackfill(sales, directory).run();
    } catch (RuntimeException e) {
      log.error("Não foi possível cadastrar os clientes do fiado", e);
    }
  }
}
