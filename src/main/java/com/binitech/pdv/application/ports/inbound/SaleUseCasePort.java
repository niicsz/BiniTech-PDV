package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.ProductSalesSummary;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleReturnRequest;
import com.binitech.pdv.utils.enums.RefundMethod;
import com.binitech.pdv.utils.enums.Role;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SaleUseCasePort {

  Sale createSale(Sale sale, String userId, String tenantId);

  Sale createSale(Sale sale, String userId, String tenantId, Role role);

  Sale authorizeSale(Sale sale, String userId, String tenantId, Role role);

  void releaseApproval(Sale sale, String tenantId);

  Sale reviewSale(String id, String tenantId, String reviewer, Role role);

  Sale findById(String id, String tenantId);

  List<Sale> listSalesByDay(LocalDate date, String tenantId);

  List<Sale> listSalesByPeriod(LocalDate startDate, LocalDate endDate, String tenantId);

  List<ProductSalesSummary> summarizeProductSales(
      LocalDate startDate, LocalDate endDate, String tenantId);

  List<Sale> listAll(String tenantId);

  List<Sale> listAll(String tenantId, int page, int size);

  List<Sale> listDebtors(String tenantId);

  Sale markAsPaid(String id, String userId, String tenantId, Role role);

  Optional<Sale> findLastSale(String userId, String tenantId);

  Sale cancelLastSale(
      String id, SaleCancellation cancellation, String userId, String tenantId, Role role);

  record SaleCancellation(RefundMethod refundMethod, String approvalId, String customerId) {

    public SaleCancellation(RefundMethod refundMethod, String approvalId) {
      this(refundMethod, approvalId, null);
    }
  }

  Sale registerReturn(
      String id, SaleReturnRequest request, String userId, String tenantId, Role role);
}
