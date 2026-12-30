package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.CustomersApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.AdjustStoreCreditDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.CreditReceiptDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.CustomerAccountDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.CustomerSummaryDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.OpenCreditSaleDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ReceiveCreditDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SaveCustomerDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.StoreCreditDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.StoreCreditEntryDTO;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CreditReceipt;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CreditRequest;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CustomerAccount;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.CustomerDraft;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.Operator;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort.StoreCreditAdjustment;
import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.PhoneNumber;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.StoreCredit;
import com.binitech.pdv.domain.StoreCreditEntry;
import com.binitech.pdv.utils.enums.PaymentMethod;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CustomerController implements CustomersApi {

  private final CustomerUseCasePort customers;
  private final AuthenticatedUserProvider userProvider;

  public CustomerController(CustomerUseCasePort customers, AuthenticatedUserProvider userProvider) {
    this.customers = customers;
    this.userProvider = userProvider;
  }

  @Override
  public ResponseEntity<List<CustomerSummaryDTO>> searchCustomers(String q, Integer limit) {
    return ResponseEntity.ok(
        customers.search(operator(), q, limit).stream()
            .map(CustomerController::toSummary)
            .toList());
  }

  @Override
  public ResponseEntity<CustomerAccountDTO> getCustomer(String id) {
    return ResponseEntity.ok(toDto(customers.get(operator(), id)));
  }

  @Override
  public ResponseEntity<CustomerAccountDTO> createCustomer(SaveCustomerDTO dto) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(toDto(customers.create(operator(), draft(dto))));
  }

  @Override
  public ResponseEntity<CustomerAccountDTO> updateCustomer(String id, SaveCustomerDTO dto) {
    return ResponseEntity.ok(toDto(customers.update(operator(), id, draft(dto))));
  }

  @Override
  public ResponseEntity<Void> deleteCustomer(String id) {
    customers.delete(operator(), id);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<CreditReceiptDTO> receiveCredit(ReceiveCreditDTO dto) {
    CreditReceipt receipt =
        customers.receiveCredit(
            operator(),
            new CreditRequest(
                dto.getSaleIds(),
                PaymentMethod.valueOf(dto.getMethod().name()),
                dto.getAmount(),
                dto.getRequestId() == null ? null : dto.getRequestId().toString()));
    return ResponseEntity.ok(
        new CreditReceiptDTO()
            .amount(receipt.amount())
            .salesCount(receipt.salesCount())
            .remaining(receipt.remaining()));
  }

  @Override
  public ResponseEntity<StoreCreditDTO> getStoreCredit(String id) {
    return ResponseEntity.ok(toDto(customers.storeCredit(operator(), id)));
  }

  @Override
  public ResponseEntity<StoreCreditDTO> adjustStoreCredit(String id, AdjustStoreCreditDTO dto) {
    return ResponseEntity.ok(
        toDto(
            customers.adjustStoreCredit(
                operator(),
                id,
                new StoreCreditAdjustment(
                    dto.getOperation() == AdjustStoreCreditDTO.OperationEnum.ADD,
                    dto.getAmount(),
                    dto.getReason(),
                    dto.getRequestId().toString()))));
  }

  private static StoreCreditDTO toDto(StoreCredit credit) {
    return new StoreCreditDTO()
        .balance(credit.balance())
        .entries(credit.entries().reversed().stream().map(CustomerController::toDto).toList());
  }

  private static StoreCreditEntryDTO toDto(StoreCreditEntry entry) {
    return new StoreCreditEntryDTO()
        .type(StoreCreditEntryDTO.TypeEnum.fromValue(entry.type().name()))
        .amount(entry.amount())
        .saleId(entry.saleId())
        .reason(entry.reason())
        .at(entry.at().atOffset(ZoneOffset.UTC))
        .username(entry.username());
  }

  private Operator operator() {
    return new Operator(
        userProvider.getUserId(),
        userProvider.getDisplayName(),
        userProvider.getTenantId(),
        userProvider.getUserRole());
  }

  private static CustomerDraft draft(SaveCustomerDTO dto) {
    return new CustomerDraft(dto.getName(), dto.getPhone(), dto.getDocument(), dto.getNotes());
  }

  private static CustomerSummaryDTO toSummary(Customer customer) {
    return new CustomerSummaryDTO()
        .id(customer.id())
        .name(customer.name())
        .phone(PhoneNumber.format(customer.phone()));
  }

  private static CustomerAccountDTO toDto(CustomerAccount account) {
    Customer customer = account.customer();
    return new CustomerAccountDTO()
        .id(customer.id())
        .name(customer.name())
        .phone(PhoneNumber.format(customer.phone()))
        .document(customer.document())
        .notes(customer.notes())
        .openCredit(account.openCredit())
        .storeCredit(account.storeCredit())
        .openSales(account.openSales().stream().map(CustomerController::toDto).toList());
  }

  private static OpenCreditSaleDTO toDto(Sale sale) {
    return new OpenCreditSaleDTO()
        .saleId(sale.getId())
        .amount(sale.getOpenCredit())
        .paid(sale.creditReceived())
        .timestamp(sale.getTimestamp().atZone(ZoneId.systemDefault()).toOffsetDateTime())
        .products(sale.getItems().stream().map(SaleItem::getProductDescription).toList());
  }
}
