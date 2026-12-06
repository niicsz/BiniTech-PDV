package com.binitech.pdv.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.adapters.outbound.persistence.document.SaleDocument;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexField;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.index.IndexOperations;

class SaleIndexConfigurationTest {

  private static IndexInfo index(String name, IndexField... fields) {
    return new IndexInfo(List.of(fields), name, false, false, "");
  }

  private static void run(MongoTemplate mongo) throws Exception {
    new SaleIndexConfiguration()
        .ensureSalePeriodIndex(mongo)
        .run(new DefaultApplicationArguments());
  }

  @Test
  void createsTenantPeriodIndexWhenMissing() throws Exception {
    MongoTemplate mongo = mock(MongoTemplate.class);
    IndexOperations indexes = mock(IndexOperations.class);
    when(mongo.indexOps(SaleDocument.class)).thenReturn(indexes);
    when(indexes.getIndexInfo())
        .thenReturn(List.of(index("_id_", IndexField.create("_id", Sort.Direction.ASC))));

    run(mongo);

    ArgumentCaptor<Index> created = ArgumentCaptor.forClass(Index.class);
    verify(indexes).createIndex(created.capture());
    Document keys = created.getValue().getIndexKeys();
    assertEquals(List.of("tenantId", "timestamp"), List.copyOf(keys.keySet()));
    assertEquals(1, keys.get("tenantId"));
    assertEquals(-1, keys.get("timestamp"));
    assertEquals("idx_tenantId_timestamp", created.getValue().getIndexOptions().get("name"));
  }

  @Test
  void keepsExistingIndexWithAnotherName() throws Exception {
    MongoTemplate mongo = mock(MongoTemplate.class);
    IndexOperations indexes = mock(IndexOperations.class);
    when(mongo.indexOps(SaleDocument.class)).thenReturn(indexes);
    when(indexes.getIndexInfo())
        .thenReturn(
            List.of(
                index(
                    "tenantId_1_timestamp_-1",
                    IndexField.create("tenantId", Sort.Direction.ASC),
                    IndexField.create("timestamp", Sort.Direction.DESC))));

    run(mongo);

    verify(indexes, never()).createIndex(any());
  }

  @Test
  void onlyCountsIndexesThatStartWithTenantThenTimestamp() {
    assertTrue(
        SaleIndexConfiguration.coversTenantPeriod(
            index(
                "a",
                IndexField.create("tenantId", Sort.Direction.ASC),
                IndexField.create("timestamp", Sort.Direction.ASC),
                IndexField.create("paid", Sort.Direction.ASC))));
    assertFalse(
        SaleIndexConfiguration.coversTenantPeriod(
            index(
                "b",
                IndexField.create("userId", Sort.Direction.ASC),
                IndexField.create("timestamp", Sort.Direction.DESC))));
    assertFalse(
        SaleIndexConfiguration.coversTenantPeriod(
            index("c", IndexField.create("tenantId", Sort.Direction.ASC))));
  }
}
