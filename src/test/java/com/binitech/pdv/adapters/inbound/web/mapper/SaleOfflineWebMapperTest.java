package com.binitech.pdv.adapters.inbound.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.pdv.adapters.inbound.web.generated.model.CreateSaleDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.CreateSaleItemDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PaymentDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PaymentMethodEnum;
import com.binitech.pdv.domain.Sale;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SaleOfflineWebMapperTest {

  private final WebMapper mapper = new WebMapperImpl();

  private static CreateSaleDTO request() {
    return new CreateSaleDTO()
        .items(
            List.of(
                new CreateSaleItemDTO()
                    .productId("p1")
                    .quantity(BigDecimal.valueOf(2))
                    .unitPrice(9.99)))
        .payments(List.of(new PaymentDTO().method(PaymentMethodEnum.CASH).amount(20.0)))
        .clientSaleId("0b6f3c1e-3d2a-4c55-9a77-2f1e5d8c9b01");
  }

  @Test
  @DisplayName("Hora da venda sem internet vira a mesma hora no fuso do servidor")
  void offlineAtKeepsTheSameInstant() {
    OffsetDateTime soldAt = OffsetDateTime.parse("2026-12-15T12:26:01.500Z");

    Sale sale = mapper.toDomain(request().offlineAt(soldAt));

    assertThat(sale.isOffline()).isTrue();
    assertThat(sale.getClientSaleId()).isEqualTo("0b6f3c1e-3d2a-4c55-9a77-2f1e5d8c9b01");
    assertThat(sale.getTimestamp())
        .isEqualTo(LocalDateTime.ofInstant(soldAt.toInstant(), ZoneId.systemDefault()));
    assertThat(sale.getItems().getFirst().getUnitPrice()).isEqualTo(9.99);
  }

  @Test
  @DisplayName("Venda com internet não é marcada como feita sem internet")
  void onlineSaleIsNotOffline() {
    Sale sale = mapper.toDomain(request());

    assertThat(sale.isOffline()).isFalse();
    assertThat(sale.getTimestamp()).isNull();
  }
}
