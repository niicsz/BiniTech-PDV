package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort;
import com.binitech.pdv.application.ports.outbound.CashSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.CustomerRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.CashSession;
import com.binitech.pdv.domain.CreditPayment;
import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.PhoneNumber;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.StoreCredit;
import com.binitech.pdv.domain.StoreCreditEntry;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.StoreCreditEntryType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CustomerUseCaseImpl implements CustomerUseCasePort {

  static final int DEFAULT_LIMIT = 10;
  static final int MAX_LIMIT = 100;
  static final int MAX_SALES = 200;
  private static final Locale BRAZIL = Locale.forLanguageTag("pt-BR");

  private static final Logger log = LoggerFactory.getLogger(CustomerUseCaseImpl.class);

  private final CustomerRepositoryPort customers;
  private final SaleRepositoryPort sales;
  private final CashSessionRepositoryPort cashSessions;
  private final CustomerDirectory directory;
  private final StoreCreditLedger storeCredit;
  private final Clock clock;

  public CustomerUseCaseImpl(
      CustomerRepositoryPort customers,
      SaleRepositoryPort sales,
      CashSessionRepositoryPort cashSessions,
      CustomerDirectory directory,
      StoreCreditLedger storeCredit,
      Clock clock) {
    this.customers = customers;
    this.sales = sales;
    this.cashSessions = cashSessions;
    this.directory = directory;
    this.storeCredit = storeCredit;
    this.clock = clock;
  }

  @Override
  public List<Customer> search(Operator operator, String term, Integer limit) {
    int size = limit == null ? DEFAULT_LIMIT : Math.clamp(limit, 1, MAX_LIMIT);
    return customers.search(operator.tenantId(), term == null ? "" : term, size);
  }

  @Override
  public CustomerAccount get(Operator operator, String id) {
    return account(find(operator, id));
  }

  @Override
  public CustomerAccount create(Operator operator, CustomerDraft draft) {
    Instant now = clock.instant();
    Customer customer =
        fromDraft(UUID.randomUUID().toString(), operator.tenantId(), draft, now, now);
    requireUnique(customer);
    customers.insert(customer);
    return account(customer);
  }

  @Override
  public CustomerAccount update(Operator operator, String id, CustomerDraft draft) {
    Customer current = find(operator, id);
    Customer changed =
        fromDraft(id, operator.tenantId(), draft, current.createdAt(), clock.instant());
    requireUnique(changed);
    return account(customers.update(changed));
  }

  @Override
  public void delete(Operator operator, String id) {
    if (operator.role() == null || !operator.role().managesStore()) {
      throw new PermissionDeniedException("Só o administrador da loja exclui clientes.");
    }
    CustomerAccount account = get(operator, id);
    if (account.openCredit() > 0) {
      throw new BusinessException(
          "Este cliente tem fiado em aberto. Receba o valor antes de excluir o cadastro.");
    }
    if (account.storeCredit() > 0) {
      throw new BusinessException(
          "Este cliente ainda tem "
              + brl(Money.of(account.storeCredit()))
              + " de crédito na loja. Use ou retire o crédito antes de excluir o cadastro.");
    }
    customers.delete(id, operator.tenantId());
    if (log.isInfoEnabled()) {
      log.info(
          "Cliente excluído do cadastro: tenantId={} cliente={}",
          LogSanitizer.maskId(operator.tenantId()),
          LogSanitizer.maskId(id));
    }
  }

  @Override
  public StoreCredit storeCredit(Operator operator, String id) {
    return storeCredit.statement(find(operator, id).id(), operator.tenantId());
  }

  @Override
  public StoreCredit adjustStoreCredit(
      Operator operator, String id, StoreCreditAdjustment adjustment) {
    if (operator.role() == null || !operator.role().managesStore()) {
      throw new PermissionDeniedException(
          "Só o administrador da loja lança crédito para clientes.");
    }
    String reason = adjustment.reason() == null ? "" : adjustment.reason().trim();
    if (reason.isEmpty()) {
      throw new BusinessException("Informe o motivo do lançamento.");
    }
    if (adjustment.amount() == null || Money.of(adjustment.amount()).signum() <= 0) {
      throw new BusinessException("Informe um valor maior que zero.");
    }
    String customerId = find(operator, id).id();
    double amount = Money.round(adjustment.amount());
    storeCredit.adjust(
        customerId,
        operator.tenantId(),
        new StoreCreditEntry(
            "ajuste:" + adjustment.requestId(),
            adjustment.add() ? StoreCreditEntryType.GRANT : StoreCreditEntryType.REMOVAL,
            adjustment.add() ? amount : -amount,
            null,
            reason,
            clock.instant(),
            operator.userId(),
            operator.username()));
    if (log.isInfoEnabled()) {
      log.info(
          "Crédito na loja lançado: tenantId={} cliente={} entrada={} valor={}",
          LogSanitizer.maskId(operator.tenantId()),
          LogSanitizer.maskId(customerId),
          adjustment.add(),
          amount);
    }
    return storeCredit.statement(customerId, operator.tenantId());
  }

  @Override
  public CreditReceipt receiveCredit(Operator operator, CreditRequest request) {
    PaymentMethod method = request.method();
    if (method == null
        || method == PaymentMethod.CREDIARIO
        || method == PaymentMethod.STORE_CREDIT) {
      throw new BusinessException("Informe como o cliente pagou.");
    }
    String cashSessionId = cashSessionFor(operator);
    List<Sale> open = openSales(operator, request);
    BigDecimal owed = Money.of(Money.sum(open.stream().map(Sale::getOpenCredit)));
    BigDecimal asked = amountToReceive(request.amount(), owed);
    LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneId.systemDefault()));
    List<Double> received =
        pay(
            open,
            asked,
            part ->
                new CreditPayment(
                    part.doubleValue(),
                    method,
                    now,
                    operator.userId(),
                    operator.username(),
                    cashSessionId,
                    request.requestId()));
    if (received.isEmpty()) {
      throw new BusinessException("Este fiado acabou de mudar. Confira o valor de novo.");
    }
    double amount = Money.sum(received.stream());
    double remaining = owed.subtract(Money.of(amount)).doubleValue();
    if (log.isInfoEnabled()) {
      log.info(
          "Fiado recebido: tenantId={} operador={} vendas={} valor={} forma={}",
          LogSanitizer.maskId(operator.tenantId()),
          LogSanitizer.maskId(operator.userId()),
          received.size(),
          amount,
          method);
    }
    return new CreditReceipt(amount, received.size(), remaining);
  }

  private String cashSessionFor(Operator operator) {
    String cashSessionId =
        cashSessions
            .findOpen(operator.tenantId(), operator.userId())
            .map(CashSession::getId)
            .orElse(null);
    if (cashSessionId == null && !operator.role().managesStore()) {
      throw new BusinessException("Abra o caixa para receber o fiado.");
    }
    return cashSessionId;
  }

  private List<Sale> openSales(Operator operator, CreditRequest request) {
    List<String> ids =
        request.saleIds() == null ? List.of() : request.saleIds().stream().distinct().toList();
    if (ids.isEmpty() || ids.size() > MAX_SALES) {
      throw new BusinessException("Escolha de 1 a " + MAX_SALES + " vendas para receber.");
    }
    List<Sale> open = new ArrayList<>();
    for (String id : ids) {
      open.add(openSale(operator, id, request.requestId()));
    }
    open.sort(
        Comparator.comparing(Sale::getTimestamp, Comparator.nullsLast(Comparator.naturalOrder())));
    return open;
  }

  private static BigDecimal amountToReceive(Double amount, BigDecimal owed) {
    BigDecimal asked = amount == null ? owed : Money.of(amount);
    if (asked.signum() <= 0) {
      throw new BusinessException("Informe um valor maior que zero.");
    }
    if (asked.compareTo(owed) > 0) {
      throw new BusinessException(
          "O valor passa do que o cliente deve nestas vendas, que é " + brl(owed) + ".");
    }
    return asked;
  }

  private List<Double> pay(
      List<Sale> open, BigDecimal asked, Function<BigDecimal, CreditPayment> paymentOf) {
    List<Double> received = new ArrayList<>();
    BigDecimal left = asked;
    Iterator<Sale> next = open.iterator();
    boolean stored = true;
    while (stored && left.signum() > 0 && next.hasNext()) {
      Sale sale = next.next();
      BigDecimal part = left.min(Money.of(sale.getOpenCredit()));
      stored = sales.addCreditPayment(sale, paymentOf.apply(part));
      if (stored) {
        received.add(part.doubleValue());
        left = left.subtract(part);
      }
    }
    return received;
  }

  private static String brl(BigDecimal value) {
    return "R$ " + String.format(BRAZIL, "%,.2f", value);
  }

  private Sale openSale(Operator operator, String id, String requestId) {
    Sale sale =
        sales
            .findById(id)
            .filter(found -> Objects.equals(operator.tenantId(), found.getTenantId()))
            .orElseThrow(() -> new ResourceNotFoundException("Venda", "id", id));
    if (sale.hasCreditRequest(requestId)) {
      throw new BusinessException("Este recebimento já foi registrado.");
    }
    if (sale.getOpenCredit() <= 0) {
      throw new BusinessException("Uma das vendas já foi recebida. Atualize a lista e confira.");
    }
    return sale;
  }

  private CustomerAccount account(Customer customer) {
    List<Sale> open = sales.findOpenCreditByCustomer(customer.tenantId(), customer.id());
    return new CustomerAccount(
        customer,
        open,
        Money.sum(open.stream().map(Sale::getOpenCredit)),
        storeCredit.statement(customer.id(), customer.tenantId()).balance());
  }

  private Customer find(Operator operator, String id) {
    return customers
        .find(id, operator.tenantId())
        .orElseThrow(() -> new ResourceNotFoundException("Cliente", "id", id));
  }

  private void requireUnique(Customer customer) {
    Optional<Customer> same =
        customer.phone() == null
            ? Optional.empty()
            : directory.match(customer.tenantId(), customer.name(), customer.phone());
    if (same.isPresent() && !same.get().id().equals(customer.id())) {
      throw new BusinessException(
          "Este telefone já é do cliente " + same.get().name() + ". Use o cadastro que já existe.");
    }
  }

  private static Customer fromDraft(
      String id, String tenantId, CustomerDraft draft, Instant createdAt, Instant updatedAt) {
    return new Customer(
            id,
            tenantId,
            CustomerDirectory.clean(draft.name()),
            PhoneNumber.digits(draft.phone()),
            document(draft.document()),
            draft.notes() == null || draft.notes().isBlank() ? null : draft.notes().trim(),
            createdAt,
            updatedAt)
        .validated();
  }

  private static String document(String value) {
    if (value == null) {
      return null;
    }
    String document = value.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "");
    return document.isEmpty() ? null : document;
  }
}
