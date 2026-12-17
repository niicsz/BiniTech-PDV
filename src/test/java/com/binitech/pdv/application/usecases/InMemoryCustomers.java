package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.CustomerRepositoryPort;
import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.CustomerName;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

class InMemoryCustomers implements CustomerRepositoryPort {

  final Map<String, Customer> byId = new LinkedHashMap<>();

  @Override
  public boolean insert(Customer customer) {
    return byId.putIfAbsent(customer.id(), customer) == null;
  }

  @Override
  public Customer update(Customer customer) {
    byId.put(customer.id(), customer);
    return customer;
  }

  @Override
  public Optional<Customer> find(String id, String tenantId) {
    return Optional.ofNullable(byId.get(id)).filter(c -> c.tenantId().equals(tenantId));
  }

  @Override
  public List<Customer> findByPhone(String tenantId, String phone) {
    return byId.values().stream()
        .filter(c -> c.tenantId().equals(tenantId) && phone.equals(c.phone()))
        .toList();
  }

  @Override
  public List<Customer> search(String tenantId, String term, int limit) {
    String name = CustomerName.normalize(term);
    return byId.values().stream()
        .filter(c -> c.tenantId().equals(tenantId))
        .filter(c -> CustomerName.normalize(c.name()).contains(name))
        .limit(limit)
        .toList();
  }

  @Override
  public boolean delete(String id, String tenantId) {
    return find(id, tenantId).map(c -> byId.remove(c.id())).isPresent();
  }
}
