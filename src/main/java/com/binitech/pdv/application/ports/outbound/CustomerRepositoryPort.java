package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.Customer;
import java.util.List;
import java.util.Optional;

public interface CustomerRepositoryPort {

  boolean insert(Customer customer);

  Customer update(Customer customer);

  Optional<Customer> find(String id, String tenantId);

  List<Customer> findByPhone(String tenantId, String phone);

  List<Customer> search(String tenantId, String term, int limit);

  boolean delete(String id, String tenantId);
}
