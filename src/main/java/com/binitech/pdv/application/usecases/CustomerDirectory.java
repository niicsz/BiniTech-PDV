package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.CustomerRepositoryPort;
import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.CustomerName;
import com.binitech.pdv.domain.PhoneNumber;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.LogSanitizer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CustomerDirectory {

  private static final Logger log = LoggerFactory.getLogger(CustomerDirectory.class);
  private static final int SEARCH_LIMIT = 50;

  private final CustomerRepositoryPort customers;
  private final Clock clock;

  public CustomerDirectory(CustomerRepositoryPort customers, Clock clock) {
    this.customers = customers;
    this.clock = clock;
  }

  public void identify(Sale sale, String tenantId) {
    String id = sale.getCustomerId();
    if (id == null || id.isBlank()) {
      sale.setCustomerId(null);
      return;
    }
    Optional<Customer> customer = customers.find(id, tenantId);
    if (customer.isEmpty()) {
      if (!sale.isOffline() && !sale.isPaymentConfirmed()) {
        throw new BusinessException("Este cliente não está mais no cadastro. Escolha de novo.");
      }
      sale.setCustomerId(null);
      return;
    }
    sale.setCustomerName(customer.get().name());
    if (customer.get().phone() != null) {
      sale.setCustomerPhone(PhoneNumber.format(customer.get().phone()));
    }
  }

  public void registerCreditCustomer(Sale sale, String tenantId) {
    if (sale.getCustomerId() != null || sale.creditAmount() <= 0) {
      return;
    }
    try {
      resolve(tenantId, sale.getCustomerName(), sale.getCustomerPhone())
          .ifPresent(customer -> sale.setCustomerId(customer.id()));
    } catch (RuntimeException e) {
      if (log.isWarnEnabled()) {
        log.warn(
            "Venda no fiado sem cliente no cadastro: tenantId={} motivo={}",
            LogSanitizer.maskId(tenantId),
            e.getClass().getSimpleName());
      }
    }
  }

  public Optional<Customer> resolve(String tenantId, String name, String phone) {
    String cleanName = clean(name);
    if (cleanName == null) {
      return Optional.empty();
    }
    String digits = PhoneNumber.digits(phone);
    Optional<Customer> known = match(tenantId, cleanName, digits);
    if (known.isPresent()) {
      return known;
    }
    Instant now = clock.instant();
    Customer customer =
        new Customer(
            automaticId(tenantId, cleanName, digits),
            tenantId,
            cleanName,
            digits,
            null,
            null,
            now,
            now);
    return customers.insert(customer)
        ? Optional.of(customer)
        : customers.find(customer.id(), tenantId);
  }

  Optional<Customer> match(String tenantId, String name, String digits) {
    List<Customer> candidates =
        digits == null
            ? customers.search(tenantId, name, SEARCH_LIMIT)
            : customers.findByPhone(tenantId, digits);
    return candidates.stream().filter(c -> c.isSamePerson(name, digits)).findFirst();
  }

  static String clean(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String text = value.trim().replaceAll("\\s+", " ");
    return text.length() > Customer.MAX_NAME ? text.substring(0, Customer.MAX_NAME) : text;
  }

  private static String automaticId(String tenantId, String name, String digits) {
    String key = "cliente:" + tenantId + ":" + digits + ":" + CustomerName.normalize(name);
    return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
  }
}
