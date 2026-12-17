package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.CustomerDocument;
import com.binitech.pdv.application.ports.outbound.CustomerRepositoryPort;
import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.CustomerName;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

@Component
public class CustomerRepositoryAdapter implements CustomerRepositoryPort {

  private static final String TENANT = "tenantId";
  private static final String SEARCH_NAME = "searchName";
  private static final String PHONE = "phone";
  private static final int MIN_DIGITS = 3;

  private final MongoTemplate mongo;

  public CustomerRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public boolean insert(Customer customer) {
    try {
      mongo.insert(toDocument(customer));
      return true;
    } catch (DuplicateKeyException _) {
      return false;
    }
  }

  @Override
  public Customer update(Customer customer) {
    return toDomain(mongo.save(toDocument(customer)));
  }

  @Override
  public Optional<Customer> find(String id, String tenantId) {
    return Optional.ofNullable(mongo.findOne(owned(id, tenantId), CustomerDocument.class))
        .map(CustomerRepositoryAdapter::toDomain);
  }

  @Override
  public List<Customer> findByPhone(String tenantId, String phone) {
    return list(Query.query(Criteria.where(TENANT).is(tenantId).and(PHONE).is(phone)));
  }

  @Override
  public List<Customer> search(String tenantId, String term, int limit) {
    Criteria criteria = Criteria.where(TENANT).is(tenantId);
    String typed = Objects.toString(term, "").trim();
    String name = CustomerName.normalize(typed);
    if (name.isEmpty() && !typed.isEmpty()) {
      return List.of();
    }
    if (!name.isEmpty()) {
      List<Criteria> options = new ArrayList<>();
      options.add(nameContains(name));
      String compact = typed.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "");
      String digits = compact.replaceAll("\\D", "");
      if (digits.length() >= MIN_DIGITS) {
        options.add(Criteria.where(PHONE).regex(digits));
        options.add(Criteria.where("document").regex("^" + compact));
      }
      criteria.orOperator(options);
    }
    return list(Query.query(criteria).with(Sort.by(SEARCH_NAME)).limit(limit));
  }

  @Override
  public boolean delete(String id, String tenantId) {
    return mongo.remove(owned(id, tenantId), CustomerDocument.class).getDeletedCount() == 1;
  }

  private static Criteria nameContains(String name) {
    return new Criteria()
        .andOperator(
            Pattern.compile(" ")
                .splitAsStream(name)
                .map(word -> Criteria.where(SEARCH_NAME).regex("(^| )" + word))
                .toList());
  }

  private static Query owned(String id, String tenantId) {
    return Query.query(Criteria.where("_id").is(id).and(TENANT).is(tenantId));
  }

  private List<Customer> list(Query query) {
    return mongo.find(query, CustomerDocument.class).stream()
        .map(CustomerRepositoryAdapter::toDomain)
        .toList();
  }

  private static CustomerDocument toDocument(Customer customer) {
    return CustomerDocument.builder()
        .id(customer.id())
        .tenantId(customer.tenantId())
        .name(customer.name())
        .searchName(CustomerName.normalize(customer.name()))
        .phone(customer.phone())
        .document(customer.document())
        .notes(customer.notes())
        .createdAt(customer.createdAt())
        .updatedAt(customer.updatedAt())
        .build();
  }

  private static Customer toDomain(CustomerDocument document) {
    return new Customer(
        document.getId(),
        document.getTenantId(),
        document.getName(),
        document.getPhone(),
        document.getDocument(),
        document.getNotes(),
        document.getCreatedAt(),
        document.getUpdatedAt());
  }
}
