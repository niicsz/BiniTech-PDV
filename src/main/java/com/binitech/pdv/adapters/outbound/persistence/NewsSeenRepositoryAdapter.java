package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.NewsSeenDocument;
import com.binitech.pdv.application.ports.outbound.NewsSeenRepositoryPort;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
public class NewsSeenRepositoryAdapter implements NewsSeenRepositoryPort {

  private final MongoTemplate mongo;

  public NewsSeenRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public Optional<LocalDate> seenUpTo(String userId, String tenantId) {
    Query query = Query.query(Criteria.where("_id").is(userId).and("tenantId").is(tenantId));
    return Optional.ofNullable(mongo.findOne(query, NewsSeenDocument.class))
        .map(NewsSeenDocument::getSeenUpTo);
  }

  @Override
  public void markSeen(String userId, String tenantId, LocalDate seenUpTo) {
    Update update =
        new Update()
            .max("seenUpTo", seenUpTo)
            .set("tenantId", tenantId)
            .set("updatedAt", Instant.now());
    mongo.upsert(Query.query(Criteria.where("_id").is(userId)), update, NewsSeenDocument.class);
  }
}
