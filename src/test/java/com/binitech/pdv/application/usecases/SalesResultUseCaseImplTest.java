package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.utils.enums.Role;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SalesResultUseCaseImplTest {

  private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);

  private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
  private final SalesResultUseCaseImpl useCase =
      new SalesResultUseCaseImpl(sales, ZoneId.of("America/Sao_Paulo"));

  @Test
  @DisplayName("Busca só a loja do usuário, pelos dias de Brasília")
  void usesBusinessDays() {
    Instant start = Instant.parse("2026-12-01T03:00:00Z");
    Instant end = Instant.parse("2027-01-01T03:00:00Z");
    when(sales.findByTimestampRangeAndTenantId(start, end, "t1")).thenReturn(List.of());

    assertThat(
            useCase
                .salesResult(DAY_1, LocalDate.of(2026, 12, 31), "t1", Role.TENANT_ADMIN)
                .products())
        .isEmpty();

    verify(sales).findByTimestampRangeAndTenantId(start, end, "t1");
  }

  @Test
  @DisplayName("Operador não vê o resultado da loja")
  void operatorIsDenied() {
    assertThatThrownBy(() -> useCase.salesResult(DAY_1, DAY_1, "t1", Role.OPERATOR))
        .isInstanceOf(PermissionDeniedException.class);
    verifyNoInteractions(sales);
  }

  @Test
  @DisplayName("Recusa período vazio, invertido ou com mais de 31 dias")
  void rejectsInvalidPeriod() {
    LocalDate before = DAY_1.minusDays(1);
    LocalDate tooLong = DAY_1.plusDays(31);
    assertThatThrownBy(() -> useCase.salesResult(null, DAY_1, "t1", Role.TENANT_ADMIN))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.salesResult(DAY_1, before, "t1", Role.TENANT_ADMIN))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.salesResult(DAY_1, tooLong, "t1", Role.TENANT_ADMIN))
        .hasMessageContaining("31 dias");
  }
}
