package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

public record ReportPeriod(LocalDate start, LocalDate end) {

  public static final int MAX_DAYS = 31;

  public static ReportPeriod of(LocalDate start, LocalDate end) {
    if (start == null || end == null) {
      throw new BusinessException("Informe a data inicial e a data final do período.");
    }
    if (end.isBefore(start)) {
      throw new BusinessException("A data final não pode ser anterior à data inicial.");
    }
    if (ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) {
      throw new BusinessException(
          "O período pode ter no máximo " + MAX_DAYS + " dias. Escolha um intervalo menor.");
    }
    return new ReportPeriod(start, end);
  }

  public Instant startInclusive(ZoneId zone) {
    return start.atStartOfDay(zone).toInstant();
  }

  public Instant endExclusive(ZoneId zone) {
    return end.plusDays(1).atStartOfDay(zone).toInstant();
  }
}
