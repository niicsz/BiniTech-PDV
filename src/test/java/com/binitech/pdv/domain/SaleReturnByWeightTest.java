package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ProductUnit;
import com.binitech.pdv.utils.enums.RefundMethod;
import com.binitech.pdv.utils.enums.SaleStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SaleReturnByWeightTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 11, 10, 0);

  private static Sale sale() {
    SaleItem cheese = new SaleItem("kg", "Queijo", new BigDecimal("1.250"), 40.00, 20.00);
    cheese.setUnit(ProductUnit.KG);
    SaleItem soda = new SaleItem("un", "Refri", 2, 8.00, 4.00);
    Sale sale = new Sale();
    sale.setItems(new ArrayList<>(List.of(cheese, soda)));
    sale.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CASH, 66.00))));
    sale.setPaid(true);
    sale.recalculate();
    return sale;
  }

  private static SaleReturnRequest request(String productId, String quantity) {
    return new SaleReturnRequest(
        Map.of(productId, new BigDecimal(quantity)), RefundMethod.CASH, null, true);
  }

  @Test
  @DisplayName("Devolve parte do peso com reembolso e custo proporcionais")
  void partialWeight() {
    Sale sale = sale();

    SaleReturn saleReturn = sale.registerReturn(request("kg", "0.5"), "r1", "u1", NOW);

    SaleItem returned = saleReturn.getItems().get(0);
    assertThat(returned.getQuantity()).isEqualTo(new BigDecimal("0.500"));
    assertThat(returned.getUnit()).isEqualTo(ProductUnit.KG);
    assertThat(saleReturn.getRefundAmount()).isEqualTo(20.00);
    assertThat(saleReturn.getRefundCost()).isEqualTo(10.00);
    assertThat(sale.returnedQuantity("kg")).isEqualTo(new BigDecimal("0.500"));
    assertThat(sale.getStatus()).isEqualTo(SaleStatus.PARTIALLY_RETURNED);
  }

  @Test
  @DisplayName("Não deixa devolver mais peso que o vendido e mostra o disponível com vírgula")
  void cannotReturnMoreThanSold() {
    Sale sale = sale();
    sale.registerReturn(request("kg", "1"), "r1", "u1", NOW);

    SaleReturnRequest tooMuch = request("kg", "0.3");
    assertThatThrownBy(() -> sale.registerReturn(tooMuch, "r2", "u1", NOW))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Disponível: 0,25");
  }

  @Test
  @DisplayName("Item por unidade não aceita devolução fracionada")
  void unitItemRejectsFraction() {
    Sale sale = sale();
    SaleReturnRequest half = request("un", "0.5");
    assertThatThrownBy(() -> sale.registerReturn(half, "r1", "u1", NOW))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("vendido por unidade");
  }

  @Test
  @DisplayName("Devolver todo o peso e todas as unidades fecha a venda como devolvida")
  void fullReturn() {
    Sale sale = sale();
    sale.registerReturn(request("kg", "1.25"), "r1", "u1", NOW);
    sale.registerReturn(request("un", "2"), "r2", "u1", NOW);

    assertThat(sale.getStatus()).isEqualTo(SaleStatus.RETURNED);
  }

  @Test
  @DisplayName("Relatório por produto soma o peso vendido menos o devolvido e guarda a unidade")
  void reportByWeight() {
    Sale sale = sale();
    sale.setTimestamp(NOW);
    sale.registerReturn(request("kg", "0.25"), "r1", "u1", NOW);

    ProductSalesSummary cheese =
        ProductSalesReport.summarize(List.of(sale)).stream()
            .filter(s -> s.productId().equals("kg"))
            .findFirst()
            .orElseThrow();

    assertThat(cheese.quantity()).isEqualTo(new BigDecimal("1.000"));
    assertThat(cheese.unit()).isEqualTo(ProductUnit.KG);
    assertThat(cheese.totalAmount()).isEqualTo(40.00);
    assertThat(cheese.averagePrice()).isEqualTo(40.00);
  }
}
