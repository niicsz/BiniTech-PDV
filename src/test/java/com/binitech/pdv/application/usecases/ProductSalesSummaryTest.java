package com.binitech.pdv.application.usecases;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.ProductSalesSummary;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.SaleReturnRequest;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.ProductUnit;
import com.binitech.pdv.utils.enums.RefundMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductSalesSummaryTest {

  private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");
  private static final LocalDate START = LocalDate.of(2026, 11, 1);
  private static final LocalDate END = LocalDate.of(2026, 11, 7);
  private static final String TENANT = "tenant1";

  @Mock private SaleRepositoryPort saleRepository;
  @Mock private ProductRepositoryPort productRepository;

  private SaleUseCaseImpl saleUseCase;

  @BeforeEach
  void setUp() {
    saleUseCase = new SaleUseCaseImpl(saleRepository, productRepository, BUSINESS_ZONE);
  }

  private static SaleItem item(String productId, String description, int quantity, double price) {
    return new SaleItem(productId, description, quantity, price, price / 2);
  }

  private static Sale sale(LocalDateTime timestamp, double discount, SaleItem... items) {
    Sale sale = new Sale();
    sale.setTimestamp(timestamp);
    sale.setDiscount(discount);
    for (SaleItem saleItem : items) {
      sale.addItem(saleItem);
    }
    return sale;
  }

  private static Sale sale(SaleItem... items) {
    return sale(LocalDateTime.of(2026, 11, 3, 10, 0), 0, items);
  }

  private static void returnItems(Sale sale, Map<String, Integer> quantities) {
    sale.registerReturn(
        new SaleReturnRequest(decimals(quantities), RefundMethod.CASH, null, true),
        "r-" + sale.getReturns().size(),
        "user1",
        LocalDateTime.of(2026, 11, 4, 9, 0));
  }

  private List<ProductSalesSummary> summarize(Sale... sales) {
    when(saleRepository.findByTimestampRangeAndTenantId(any(), any(), eq(TENANT)))
        .thenReturn(List.of(sales));
    return saleUseCase.summarizeProductSales(START, END, TENANT);
  }

  @Test
  @DisplayName("Duas vendas do mesmo produto somam quantidade e valor")
  void sumsQuantityAndAmountAcrossSales() {
    List<ProductSalesSummary> result =
        summarize(
            sale(item("p01", "Coca-Cola 2L", 2, 12.50)),
            sale(item("p01", "Coca-Cola 2L", 3, 12.50)));

    assertEquals(
        List.of(
            new ProductSalesSummary(
                "p01", "Coca-Cola 2L", Quantity.of(5), ProductUnit.UN, 62.50, 12.50)),
        result);
  }

  @Test
  @DisplayName("Consulta só as vendas da loja, do início do primeiro dia ao fim do último")
  void queriesTenantSalesInBusinessDays() {
    summarize();

    verify(saleRepository)
        .findByTimestampRangeAndTenantId(
            Instant.parse("2026-11-01T03:00:00Z"), Instant.parse("2026-11-08T03:00:00Z"), TENANT);
  }

  @Test
  @DisplayName("Venda com desconto entra pelo valor líquido")
  void usesNetAmountAfterDiscount() {
    List<ProductSalesSummary> result =
        summarize(
            sale(
                LocalDateTime.of(2026, 11, 3, 10, 0),
                5.00,
                item("p01", "Coca-Cola 2L", 2, 10.00),
                item("p02", "Pão francês", 10, 1.00)));

    assertEquals(
        List.of(
            new ProductSalesSummary(
                "p01", "Coca-Cola 2L", Quantity.of(2), ProductUnit.UN, 16.66, 8.33),
            new ProductSalesSummary(
                "p02", "Pão francês", Quantity.of(10), ProductUnit.UN, 8.34, 0.83)),
        result);
  }

  @Test
  @DisplayName("Devolução parcial reduz quantidade e valor")
  void partialReturnReducesQuantityAndAmount() {
    Sale sale = sale(item("p01", "Coca-Cola 2L", 4, 12.50));
    returnItems(sale, Map.of("p01", 1));

    List<ProductSalesSummary> result = summarize(sale);

    assertEquals(
        List.of(
            new ProductSalesSummary(
                "p01", "Coca-Cola 2L", Quantity.of(3), ProductUnit.UN, 37.50, 12.50)),
        result);
  }

  @Test
  @DisplayName("Devolução parcial de venda com desconto devolve a parte proporcional do desconto")
  void partialReturnWithDiscountUsesNetAmount() {
    Sale sale = sale(LocalDateTime.of(2026, 11, 3, 10, 0), 3.00, item("p01", "Suco", 3, 10.00));
    returnItems(sale, Map.of("p01", 1));

    List<ProductSalesSummary> result = summarize(sale);

    assertEquals(
        List.of(
            new ProductSalesSummary("p01", "Suco", Quantity.of(2), ProductUnit.UN, 18.00, 9.00)),
        result);
  }

  @Test
  @DisplayName("Devolução total tira o produto da lista")
  void fullReturnRemovesProduct() {
    Sale returned = sale(item("p01", "Coca-Cola 2L", 2, 12.50), item("p02", "Pão francês", 5, 1));
    returnItems(returned, Map.of("p01", 1));
    returnItems(returned, Map.of("p01", 1));

    List<ProductSalesSummary> result = summarize(returned);

    assertEquals(
        List.of(
            new ProductSalesSummary(
                "p02", "Pão francês", Quantity.of(5), ProductUnit.UN, 5.00, 1.00)),
        result);
  }

  @Test
  @DisplayName("Lista vem do maior valor para o menor")
  void sortsByAmountDescending() {
    List<ProductSalesSummary> result =
        summarize(
            sale(item("p01", "Bala", 10, 0.50), item("p02", "Picanha", 1, 89.90)),
            sale(item("p03", "Leite", 6, 5.49)));

    assertEquals(
        List.of("p02", "p03", "p01"), result.stream().map(ProductSalesSummary::productId).toList());
  }

  @Test
  @DisplayName("Usa a descrição da venda mais recente quando o produto foi renomeado")
  void usesMostRecentDescription() {
    List<ProductSalesSummary> result =
        summarize(
            sale(LocalDateTime.of(2026, 11, 5, 8, 0), 0, item("p01", "Refri 2L", 1, 10)),
            sale(LocalDateTime.of(2026, 11, 2, 8, 0), 0, item("p01", "Refrigerante", 1, 10)));

    assertEquals("Refri 2L", result.getFirst().productDescription());
  }

  @Test
  @DisplayName("Venda antiga gravada sem o campo de devoluções entra normalmente")
  void legacySaleWithoutReturnsField() {
    Sale legacy = sale(item("p01", "Coca-Cola 2L", 2, 12.50));
    legacy.setReturns(null);

    List<ProductSalesSummary> result = summarize(legacy);

    assertEquals(
        List.of(
            new ProductSalesSummary(
                "p01", "Coca-Cola 2L", Quantity.of(2), ProductUnit.UN, 25.00, 12.50)),
        result);
  }

  @Test
  @DisplayName("Período sem vendas devolve lista vazia")
  void emptyPeriodReturnsEmptyList() {
    assertTrue(summarize().isEmpty());
  }

  @Test
  @DisplayName("Aceita período de exatamente 31 dias")
  void acceptsThirtyOneDays() {
    when(saleRepository.findByTimestampRangeAndTenantId(any(), any(), eq(TENANT)))
        .thenReturn(List.of());

    assertTrue(
        saleUseCase
            .summarizeProductSales(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), TENANT)
            .isEmpty());
  }

  @Test
  @DisplayName("Período maior que 31 dias gera erro")
  void rejectsPeriodLongerThanThirtyOneDays() {
    LocalDate start = LocalDate.of(2026, 1, 1);
    LocalDate end = LocalDate.of(2026, 2, 1);

    BusinessException ex =
        assertThrows(
            BusinessException.class, () -> saleUseCase.summarizeProductSales(start, end, TENANT));

    assertTrue(ex.getMessage().contains("31 dias"));
    verifyNoInteractions(saleRepository);
  }

  @Test
  @DisplayName("Data final antes da inicial gera erro")
  void rejectsInvertedDates() {
    LocalDate start = LocalDate.of(2026, 1, 10);
    LocalDate end = LocalDate.of(2026, 1, 9);

    assertThrows(
        BusinessException.class, () -> saleUseCase.summarizeProductSales(start, end, TENANT));

    verifyNoInteractions(saleRepository);
  }

  @Test
  @DisplayName("Datas ausentes geram erro")
  void rejectsMissingDates() {
    assertThrows(
        BusinessException.class, () -> saleUseCase.summarizeProductSales(null, END, TENANT));
    assertThrows(
        BusinessException.class, () -> saleUseCase.summarizeProductSales(START, null, TENANT));

    verifyNoInteractions(saleRepository);
  }

  private static Map<String, BigDecimal> decimals(Map<String, Integer> quantities) {
    Map<String, BigDecimal> result = new java.util.LinkedHashMap<>();
    quantities.forEach((id, quantity) -> result.put(id, BigDecimal.valueOf(quantity)));
    return result;
  }
}
