package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.StoreCreditDocument;
import com.binitech.pdv.application.ports.outbound.StoreCreditRepositoryPort;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.StoreCredit;
import com.binitech.pdv.domain.StoreCreditEntry;
import com.binitech.pdv.utils.enums.StoreCreditEntryType;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
public class StoreCreditRepositoryAdapter implements StoreCreditRepositoryPort {

  static final int MAX_ENTRIES = 500;
  private static final String BALANCE = "balanceCents";
  private static final String ENTRIES = "entries";
  private static final String ENTRY_ID = "entries.entryId";

  private final MongoTemplate mongo;

  public StoreCreditRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public StoreCredit find(String customerId, String tenantId) {
    StoreCreditDocument document =
        mongo.findOne(Query.query(owned(customerId, tenantId)), StoreCreditDocument.class);
    if (document == null) {
      return StoreCredit.empty(customerId);
    }
    List<StoreCreditDocument.Entry> entries =
        document.getEntries() == null ? List.of() : document.getEntries();
    return new StoreCredit(
        customerId,
        amount(document.getBalanceCents()),
        entries.stream().map(StoreCreditRepositoryAdapter::toDomain).toList());
  }

  @Override
  public boolean apply(String customerId, String tenantId, StoreCreditEntry entry) {
    long cents = cents(entry.amount());
    if (cents >= 0) {
      return add(customerId, tenantId, entry, cents) || add(customerId, tenantId, entry, cents);
    }
    Criteria enough =
        owned(customerId, tenantId).and(ENTRY_ID).ne(entry.id()).and(BALANCE).gte(-cents);
    return mongo
                .updateFirst(Query.query(enough), change(entry, cents), StoreCreditDocument.class)
                .getModifiedCount()
            == 1
        || hasEntry(customerId, tenantId, entry.id());
  }

  @Override
  public boolean undo(String customerId, String tenantId, StoreCreditEntry entry) {
    long cents = cents(entry.amount());
    Criteria applied = owned(customerId, tenantId).and(ENTRY_ID).is(entry.id());
    if (cents > 0) {
      applied.and(BALANCE).gte(cents);
    }
    Update update =
        new Update()
            .inc(BALANCE, -cents)
            .pull(ENTRIES, Query.query(Criteria.where("entryId").is(entry.id())));
    return mongo
            .updateFirst(Query.query(applied), update, StoreCreditDocument.class)
            .getModifiedCount()
        == 1;
  }

  @Override
  public void attachSale(String customerId, String tenantId, String entryId, String saleId) {
    mongo.updateFirst(
        Query.query(owned(customerId, tenantId).and(ENTRY_ID).is(entryId)),
        new Update().set("entries.$.saleId", saleId),
        StoreCreditDocument.class);
  }

  private boolean add(String customerId, String tenantId, StoreCreditEntry entry, long cents) {
    try {
      mongo.upsert(
          Query.query(owned(customerId, tenantId).and(ENTRY_ID).ne(entry.id())),
          change(entry, cents),
          StoreCreditDocument.class);
      return true;
    } catch (DuplicateKeyException _) {
      return hasEntry(customerId, tenantId, entry.id());
    }
  }

  private boolean hasEntry(String customerId, String tenantId, String entryId) {
    return mongo.exists(
        Query.query(owned(customerId, tenantId).and(ENTRY_ID).is(entryId)),
        StoreCreditDocument.class);
  }

  private static Update change(StoreCreditEntry entry, long cents) {
    return new Update()
        .inc(BALANCE, cents)
        .push(ENTRIES)
        .slice(-MAX_ENTRIES)
        .each(toDocument(entry, cents));
  }

  private static Criteria owned(String customerId, String tenantId) {
    return Criteria.where("_id").is(customerId).and("tenantId").is(tenantId);
  }

  private static long cents(double amount) {
    return Money.of(amount).movePointRight(2).longValueExact();
  }

  private static double amount(long cents) {
    return BigDecimal.valueOf(cents, 2).doubleValue();
  }

  private static StoreCreditDocument.Entry toDocument(StoreCreditEntry entry, long cents) {
    return StoreCreditDocument.Entry.builder()
        .entryId(entry.id())
        .type(entry.type().name())
        .amountCents(cents)
        .saleId(entry.saleId())
        .reason(entry.reason())
        .at(entry.at())
        .userId(entry.userId())
        .username(entry.username())
        .build();
  }

  private static StoreCreditEntry toDomain(StoreCreditDocument.Entry entry) {
    return new StoreCreditEntry(
        entry.getEntryId(),
        StoreCreditEntryType.valueOf(entry.getType()),
        amount(entry.getAmountCents()),
        entry.getSaleId(),
        entry.getReason(),
        entry.getAt(),
        entry.getUserId(),
        entry.getUsername());
  }
}
