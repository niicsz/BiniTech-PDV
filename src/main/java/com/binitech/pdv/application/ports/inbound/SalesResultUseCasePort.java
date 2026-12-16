package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.SalesResult;
import com.binitech.pdv.utils.enums.Role;
import java.time.LocalDate;

public interface SalesResultUseCasePort {

  SalesResult salesResult(LocalDate startDate, LocalDate endDate, String tenantId, Role role);
}
