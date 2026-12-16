package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.SalesResultUseCasePort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.ReportPeriod;
import com.binitech.pdv.domain.SalesResult;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.utils.enums.Role;
import java.time.LocalDate;
import java.time.ZoneId;

public class SalesResultUseCaseImpl implements SalesResultUseCasePort {

  private final SaleRepositoryPort sales;
  private final ZoneId businessZone;

  public SalesResultUseCaseImpl(SaleRepositoryPort sales, ZoneId businessZone) {
    this.sales = sales;
    this.businessZone = businessZone;
  }

  @Override
  public SalesResult salesResult(
      LocalDate startDate, LocalDate endDate, String tenantId, Role role) {
    if (role == null || !role.managesStore()) {
      throw new PermissionDeniedException(
          "Só o administrador da loja vê o resultado e a curva ABC.");
    }
    ReportPeriod period = ReportPeriod.of(startDate, endDate);
    return SalesResult.of(
        sales.findByTimestampRangeAndTenantId(
            period.startInclusive(businessZone), period.endExclusive(businessZone), tenantId));
  }
}
