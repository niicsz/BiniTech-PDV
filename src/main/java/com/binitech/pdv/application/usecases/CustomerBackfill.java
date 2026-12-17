package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.Customer;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.utils.LogSanitizer;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CustomerBackfill {

  static final int BATCH = 200;

  private static final Logger log = LoggerFactory.getLogger(CustomerBackfill.class);

  private final SaleRepositoryPort sales;
  private final CustomerDirectory directory;

  public CustomerBackfill(SaleRepositoryPort sales, CustomerDirectory directory) {
    this.sales = sales;
    this.directory = directory;
  }

  public int run() {
    int total = 0;
    int linked;
    do {
      linked = 0;
      List<Sale> batch = sales.findCreditSalesWithoutCustomer(BATCH);
      for (Sale sale : batch) {
        if (link(sale)) {
          linked++;
        }
      }
      total += linked;
    } while (linked > 0);
    if (total > 0) {
      log.info("Clientes do fiado cadastrados a partir das vendas: vendas ligadas={}", total);
    }
    return total;
  }

  private boolean link(Sale sale) {
    try {
      Optional<Customer> customer =
          directory.resolve(sale.getTenantId(), sale.getCustomerName(), sale.getCustomerPhone());
      return customer.isPresent()
          && sales.linkCustomer(sale.getId(), sale.getTenantId(), customer.get().id());
    } catch (RuntimeException e) {
      log.warn(
          "Venda no fiado sem ligação com o cadastro: venda={} motivo={}",
          LogSanitizer.maskId(sale.getId()),
          e.getClass().getSimpleName());
      return false;
    }
  }
}
