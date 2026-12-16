package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.ReportsApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.AbcClassDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.IncomeStatementDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ProductResultDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ProductUnitDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SalesResultDTO;
import com.binitech.pdv.application.ports.inbound.SalesResultUseCasePort;
import com.binitech.pdv.domain.IncomeStatement;
import com.binitech.pdv.domain.ProductResult;
import com.binitech.pdv.domain.SalesResult;
import java.time.LocalDate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReportController implements ReportsApi {

  private final SalesResultUseCasePort reports;
  private final AuthenticatedUserProvider userProvider;

  public ReportController(SalesResultUseCasePort reports, AuthenticatedUserProvider userProvider) {
    this.reports = reports;
    this.userProvider = userProvider;
  }

  @Override
  public ResponseEntity<SalesResultDTO> getSalesResult(LocalDate startDate, LocalDate endDate) {
    SalesResult result =
        reports.salesResult(
            startDate, endDate, userProvider.getTenantId(), userProvider.getUserRole());
    return ResponseEntity.ok(
        new SalesResultDTO()
            .statement(toDto(result.statement()))
            .products(result.products().stream().map(ReportController::toDto).toList()));
  }

  private static IncomeStatementDTO toDto(IncomeStatement statement) {
    return new IncomeStatementDTO()
        .salesCount(statement.salesCount())
        .grossSales(statement.grossSales())
        .promotions(statement.promotions())
        .discounts(statement.discounts())
        .surcharges(statement.surcharges())
        .returns(statement.returns())
        .netRevenue(statement.netRevenue())
        .costOfGoods(statement.costOfGoods())
        .returnLosses(statement.returnLosses())
        .grossProfit(statement.grossProfit())
        .openCredit(statement.openCredit())
        .revenueWithoutCost(statement.revenueWithoutCost());
  }

  private static ProductResultDTO toDto(ProductResult product) {
    return new ProductResultDTO()
        .productId(product.productId())
        .description(product.description())
        .unit(ProductUnitDTO.fromValue(product.unit().name()))
        .quantity(product.quantity())
        .revenue(product.revenue())
        .cost(product.cost())
        .profit(product.profit())
        .withoutCost(product.withoutCost())
        .revenueClass(AbcClassDTO.fromValue(product.revenueClass().name()))
        .profitClass(AbcClassDTO.fromValue(product.profitClass().name()));
  }
}
