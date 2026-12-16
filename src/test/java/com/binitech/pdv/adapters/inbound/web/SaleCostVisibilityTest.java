package com.binitech.pdv.adapters.inbound.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.binitech.pdv.adapters.inbound.web.generated.model.SaleDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SaleItemDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SaleReturnDTO;
import com.binitech.pdv.adapters.inbound.web.mapper.WebMapper;
import com.binitech.pdv.application.ports.inbound.SaleUseCasePort;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.utils.enums.Role;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class SaleCostVisibilityTest {

  private final SaleUseCasePort sales = mock(SaleUseCasePort.class);
  private final WebMapper mapper = mock(WebMapper.class);
  private final AuthenticatedUserProvider user = mock(AuthenticatedUserProvider.class);
  private final SaleController controller = new SaleController(sales, mapper, user);

  private static SaleDTO dto() {
    SaleItemDTO sold = new SaleItemDTO().productId("p1").unitPrice(10.0).costPrice(6.0);
    SaleItemDTO returned = new SaleItemDTO().productId("p1").costPrice(6.0);
    SaleReturnDTO saleReturn =
        new SaleReturnDTO()
            .refundAmount(10.0)
            .refundCost(6.0)
            .items(new ArrayList<>(List.of(returned)));
    return new SaleDTO()
        .totalAmount(20.0)
        .totalCost(12.0)
        .returnedCost(6.0)
        .items(new ArrayList<>(List.of(sold)))
        .returns(new ArrayList<>(List.of(saleReturn)));
  }

  @BeforeEach
  void setUp() {
    when(user.getTenantId()).thenReturn("t1");
    when(sales.findById("s1", "t1")).thenReturn(new Sale());
    when(sales.listDebtors("t1")).thenReturn(List.of(new Sale()));
    when(mapper.toDto(any(Sale.class))).thenAnswer(inv -> dto());
    when(mapper.toSaleDtoList(any())).thenAnswer(inv -> List.of(dto()));
  }

  private static void assertHidden(SaleDTO sale) {
    assertThat(sale.getTotalAmount()).isEqualTo(20.0);
    assertThat(sale.getItems().getFirst().getUnitPrice()).isEqualTo(10.0);
    assertThat(sale.getTotalCost()).isNull();
    assertThat(sale.getReturnedCost()).isNull();
    assertThat(sale.getItems().getFirst().getCostPrice()).isNull();
    assertThat(sale.getReturns().getFirst().getRefundAmount()).isEqualTo(10.0);
    assertThat(sale.getReturns().getFirst().getRefundCost()).isNull();
    assertThat(sale.getReturns().getFirst().getItems().getFirst().getCostPrice()).isNull();
  }

  @Test
  @DisplayName("Operador recebe a venda sem nenhum campo de custo, sozinha ou em lista")
  void operatorDoesNotReceiveCost() {
    when(user.getUserRole()).thenReturn(Role.OPERATOR);

    assertHidden(controller.getSaleById("s1").getBody());
    assertHidden(controller.listDebtors().getBody().getFirst());
  }

  @ParameterizedTest
  @EnumSource(names = "OPERATOR", mode = EnumSource.Mode.EXCLUDE)
  @DisplayName("Administrador continua recebendo o custo")
  void managerReceivesCost(Role role) {
    when(user.getUserRole()).thenReturn(role);

    SaleDTO sale = controller.getSaleById("s1").getBody();

    assertThat(sale.getTotalCost()).isEqualTo(12.0);
    assertThat(sale.getItems().getFirst().getCostPrice()).isEqualTo(6.0);
    assertThat(sale.getReturns().getFirst().getRefundCost()).isEqualTo(6.0);
  }
}
