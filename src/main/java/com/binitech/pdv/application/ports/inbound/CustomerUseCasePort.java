package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.Role;
import java.util.List;

public interface CustomerUseCasePort {

  List<Customer> search(Operator operator, String term, Integer limit);

  CustomerAccount get(Operator operator, String id);

  CustomerAccount create(Operator operator, CustomerDraft draft);

  CustomerAccount update(Operator operator, String id, CustomerDraft draft);

  void delete(Operator operator, String id);

  CreditReceipt receiveCredit(Operator operator, List<String> saleIds, PaymentMethod method);

  record Operator(String userId, String username, String tenantId, Role role) {}

  record CustomerDraft(String name, String phone, String document, String notes) {}

  record CustomerAccount(Customer customer, List<Sale> openSales, double openCredit) {}

  record CreditReceipt(double amount, int salesCount) {}
}
