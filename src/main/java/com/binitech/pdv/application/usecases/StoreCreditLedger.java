package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.CustomerRepositoryPort;
import com.binitech.pdv.application.ports.outbound.StoreCreditRepositoryPort;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleReturn;
import com.binitech.pdv.domain.StoreCredit;
import com.binitech.pdv.domain.StoreCreditEntry;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.StoreCreditEntryType;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class StoreCreditLedger {

  private static final Logger log = LoggerFactory.getLogger(StoreCreditLedger.class);
  private static final Locale BRAZIL = Locale.forLanguageTag("pt-BR");

  private final StoreCreditRepositoryPort credits;
  private final CustomerRepositoryPort customers;
  private final Clock clock;

  public StoreCreditLedger(
      StoreCreditRepositoryPort credits, CustomerRepositoryPort customers, Clock clock) {
    this.credits = credits;
    this.customers = customers;
    this.clock = clock;
  }

  record Movement(String customerId, String tenantId, StoreCreditEntry entry) {}

  public StoreCredit statement(String customerId, String tenantId) {
    return credits.find(customerId, tenantId);
  }

  public void requireBalance(Sale sale, String tenantId) {
    double asked = sale.storeCreditUsed();
    if (asked <= 0) {
      return;
    }
    double balance = credits.find(sale.getCustomerId(), tenantId).balance();
    if (Money.compare(balance, asked) < 0) {
      throw insufficient(balance);
    }
  }

  Movement charge(Sale sale, String userId, String tenantId) {
    double asked = sale.storeCreditUsed();
    if (asked <= 0) {
      return null;
    }
    String customerId = sale.getCustomerId();
    if (customerId != null) {
      Movement full = use(customerId, asked, userId, tenantId);
      if (full != null) {
        return full;
      }
    }
    double balance = customerId == null ? 0 : credits.find(customerId, tenantId).balance();
    if (!sale.isPaymentConfirmed()) {
      throw insufficient(balance);
    }
    Movement partial = balance > 0 ? use(customerId, balance, userId, tenantId) : null;
    double missing =
        Money.of(asked).subtract(Money.of(partial == null ? 0 : balance)).doubleValue();
    sale.setReviewReason(
        "O Pix foi recebido, mas o crédito do cliente não cobria a parte dele. Faltaram "
            + brl(missing)
            + ".");
    return partial;
  }

  private Movement use(String customerId, double amount, String userId, String tenantId) {
    StoreCreditEntry entry =
        new StoreCreditEntry(
            UUID.randomUUID().toString(),
            StoreCreditEntryType.SALE,
            -amount,
            null,
            null,
            clock.instant(),
            userId,
            null);
    return credits.apply(customerId, tenantId, entry)
        ? new Movement(customerId, tenantId, entry)
        : null;
  }

  Movement giveBack(Sale sale, SaleReturn saleReturn) {
    if (saleReturn.getStoreCredit() <= 0) {
      return null;
    }
    String customerId = saleReturn.getCustomerId();
    String tenantId = sale.getTenantId();
    if (customerId == null || customers.find(customerId, tenantId).isEmpty()) {
      throw new BusinessException(
          "Escolha o cliente do cadastro que vai receber o crédito na loja.");
    }
    StoreCreditEntry entry =
        new StoreCreditEntry(
            "devolucao:" + saleReturn.getId(),
            StoreCreditEntryType.RETURN,
            saleReturn.getStoreCredit(),
            sale.getId(),
            saleReturn.getReason(),
            clock.instant(),
            saleReturn.getUserId(),
            null);
    if (!credits.apply(customerId, tenantId, entry)) {
      throw new BusinessException("Não foi possível guardar o crédito do cliente. Tente de novo.");
    }
    return new Movement(customerId, tenantId, entry);
  }

  void attachSale(Movement movement, String saleId) {
    if (movement == null) {
      return;
    }
    try {
      credits.attachSale(movement.customerId(), movement.tenantId(), movement.entry().id(), saleId);
    } catch (RuntimeException e) {
      if (log.isWarnEnabled()) {
        log.warn(
            "Uso de crédito sem o número da venda no extrato: venda={} motivo={}",
            LogSanitizer.maskId(saleId),
            e.getClass().getSimpleName());
      }
    }
  }

  void undo(Movement movement) {
    if (movement == null) {
      return;
    }
    if (!undone(movement) && log.isErrorEnabled()) {
      log.error(
          "Movimento de crédito não desfeito: tenantId={} cliente={} valor={}",
          LogSanitizer.maskId(movement.tenantId()),
          LogSanitizer.maskId(movement.customerId()),
          movement.entry().amount());
    }
  }

  private boolean undone(Movement movement) {
    try {
      return credits.undo(movement.customerId(), movement.tenantId(), movement.entry());
    } catch (RuntimeException e) {
      log.error("Falha ao desfazer movimento de crédito", e);
      return false;
    }
  }

  void adjust(String customerId, String tenantId, StoreCreditEntry entry) {
    if (!credits.apply(customerId, tenantId, entry)) {
      throw insufficient(credits.find(customerId, tenantId).balance());
    }
  }

  private static BusinessException insufficient(double balance) {
    return new BusinessException(
        "O crédito do cliente não cobre este valor. Ele tem " + brl(balance) + ".");
  }

  private static String brl(double value) {
    return "R$ " + String.format(BRAZIL, "%,.2f", value);
  }
}
