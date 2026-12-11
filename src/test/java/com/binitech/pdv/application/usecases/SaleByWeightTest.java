package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ProductUnit;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SaleByWeightTest {

  private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
  private final ProductRepositoryPort products = mock(ProductRepositoryPort.class);
  private final SaleUseCaseImpl useCase =
      new SaleUseCaseImpl(sales, products, ZoneId.of("America/Sao_Paulo"));

  private static Product product(String id, ProductUnit unit, String stock) {
    Product p = new Product();
    p.setId(id);
    p.setBarcode(id);
    p.setDescription("Queijo " + id);
    p.setPrice(39.90);
    p.setCostPrice(20.00);
    p.setUnit(unit);
    p.setStockQuantity(new BigDecimal(stock));
    p.setActive(true);
    p.setTenantId("t1");
    return p;
  }

  private static Sale sale(String productId, String quantity, double paid) {
    SaleItem item = new SaleItem();
    item.setProductId(productId);
    item.setQuantity(new BigDecimal(quantity));
    Sale sale = new Sale();
    sale.setItems(new ArrayList<>(List.of(item)));
    sale.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CASH, paid))));
    return sale;
  }

  @Test
  @DisplayName("Venda em KG com 0,350 calcula o subtotal no centavo e baixa a fração do estoque")
  void sellsFraction() {
    when(products.findById("kg")).thenReturn(Optional.of(product("kg", ProductUnit.KG, "5")));
    when(products.decreaseStock("kg", "t1", new BigDecimal("0.350"))).thenReturn(true);
    when(sales.save(any(Sale.class))).thenAnswer(inv -> inv.getArgument(0));

    Sale saved = useCase.createSale(sale("kg", "0.35", 13.97), "u1", "t1");

    SaleItem item = saved.getItems().get(0);
    assertThat(item.getQuantity()).isEqualTo(new BigDecimal("0.350"));
    assertThat(item.getUnit()).isEqualTo(ProductUnit.KG);
    assertThat(item.getSubtotal()).isEqualTo(13.97);
    assertThat(saved.getTotalAmount()).isEqualTo(13.97);
    assertThat(saved.getTotalCost()).isEqualTo(7.00);
    verify(products).decreaseStock("kg", "t1", new BigDecimal("0.350"));
  }

  @Test
  @DisplayName("Produto por unidade recusa quantidade fracionada antes de mexer no estoque")
  void unitRejectsFraction() {
    when(products.findById("un")).thenReturn(Optional.of(product("un", ProductUnit.UN, "5")));

    Sale fractional = sale("un", "1.5", 59.85);
    assertThatThrownBy(() -> useCase.createSale(fractional, "u1", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("vendido por unidade");
    verify(products, never()).decreaseStock(anyString(), anyString(), any());
  }

  @Test
  @DisplayName("Estoque menor que o peso pedido mostra os números com vírgula")
  void insufficientStockMessage() {
    when(products.findById("kg")).thenReturn(Optional.of(product("kg", ProductUnit.KG, "0.2")));

    Sale heavy = sale("kg", "0.35", 13.97);
    assertThatThrownBy(() -> useCase.createSale(heavy, "u1", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Disponível: 0,2")
        .hasMessageContaining("Solicitado: 0,35");
  }
}
