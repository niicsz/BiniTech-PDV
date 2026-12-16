package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.pdv.utils.enums.AbcClass;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.RefundMethod;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SalesResultTest {

  private static final LocalDateTime NOON = LocalDateTime.of(2026, 12, 10, 12, 0);

  private static SaleItem item(String id, int quantity, double price, double cost) {
    SaleItem item = new SaleItem(id, "Produto " + id, quantity, price, cost);
    item.setRegularPrice(price);
    return item;
  }

  private static Sale sale(double discount, SaleItem... items) {
    Sale sale = new Sale();
    sale.setTimestamp(NOON);
    sale.setDiscount(discount);
    sale.setPaid(true);
    for (SaleItem item : items) {
      sale.addItem(item);
    }
    sale.setPayments(
        new ArrayList<>(List.of(new Payment(PaymentMethod.CASH, sale.getTotalAmount()))));
    return sale;
  }

  private static ProductResult product(String id, double revenue, double profit) {
    return new ProductResult(
        id, id, null, Quantity.of(1), revenue, revenue - profit, profit, false, null, null);
  }

  @Test
  @DisplayName("Sem venda o resultado é zero e a curva fica vazia")
  void emptyPeriod() {
    SalesResult result = SalesResult.of(List.of());

    assertThat(result.products()).isEmpty();
    assertThat(result.statement().netRevenue()).isZero();
    assertThat(result.statement().grossProfit()).isZero();
  }

  @Test
  @DisplayName("Vai do preço normal ao lucro bruto separando promoção, desconto e acréscimo")
  void statementFromGrossToProfit() {
    SaleItem fixed = item("p1", 2, 8.0, 5.0);
    fixed.applyPromotion(10.0, 8.0, 0, "m1", "Preço promocional");
    SaleItem buyThree = item("p2", 3, 4.0, 1.0);
    buyThree.applyPromotion(4.0, 4.0, 4.0, "m2", "Leve 3 pague 2");
    Sale promoted = sale(1.0, fixed, buyThree);
    Sale charged = sale(0, item("p3", 1, 100.0, 60.0));
    charged.setSurcharge(5.0);
    charged.recalculateTotal();

    IncomeStatement statement = SalesResult.of(List.of(promoted, charged)).statement();

    assertThat(statement.salesCount()).isEqualTo(2);
    assertThat(statement.grossSales()).isEqualTo(132.0);
    assertThat(statement.promotions()).isEqualTo(8.0);
    assertThat(statement.discounts()).isEqualTo(1.0);
    assertThat(statement.surcharges()).isEqualTo(5.0);
    assertThat(statement.netRevenue())
        .isEqualTo(128.0)
        .isEqualTo(Money.round(promoted.getTotalAmount() + charged.getTotalAmount()));
    assertThat(statement.costOfGoods()).isEqualTo(73.0);
    assertThat(statement.grossProfit()).isEqualTo(55.0);
  }

  @Test
  @DisplayName("Preço abaixo do normal sem promoção conta como desconto")
  void lowerPriceWithoutPromotionIsDiscount() {
    SaleItem agreed = item("p1", 2, 7.0, 5.0);
    agreed.setRegularPrice(10.0);

    IncomeStatement statement = SalesResult.of(List.of(sale(0, agreed))).statement();

    assertThat(statement.grossSales()).isEqualTo(20.0);
    assertThat(statement.discounts()).isEqualTo(6.0);
    assertThat(statement.promotions()).isZero();
  }

  @Test
  @DisplayName("Venda antiga, sem preço normal gravado, usa o preço cobrado")
  void oldSaleWithoutRegularPrice() {
    SaleItem old = new SaleItem("p1", "Antigo", 2, 7.0, 5.0);

    IncomeStatement statement = SalesResult.of(List.of(sale(0, old))).statement();

    assertThat(statement.grossSales()).isEqualTo(14.0);
    assertThat(statement.discounts()).isZero();
    assertThat(statement.grossProfit()).isEqualTo(4.0);
  }

  @Test
  @DisplayName("Devolução que volta ao estoque tira o custo; a que não volta vira perda")
  void returnsAndLosses() {
    Sale restocked = sale(0, item("p1", 2, 10.0, 6.0));
    restocked.registerReturn(
        new SaleReturnRequest(Map.of("p1", Quantity.of(1)), RefundMethod.CASH, null, true),
        "r1",
        "u1",
        NOON);
    Sale lost = sale(0, item("p1", 2, 10.0, 6.0));
    lost.registerReturn(
        new SaleReturnRequest(Map.of("p1", Quantity.of(1)), RefundMethod.CASH, "vencido", false),
        "r2",
        "u1",
        NOON);

    SalesResult result = SalesResult.of(List.of(restocked, lost));

    assertThat(result.statement().returns()).isEqualTo(20.0);
    assertThat(result.statement().netRevenue()).isEqualTo(20.0);
    assertThat(result.statement().costOfGoods()).isEqualTo(12.0);
    assertThat(result.statement().returnLosses()).isEqualTo(6.0);
    assertThat(result.statement().grossProfit()).isEqualTo(2.0);
    ProductResult product = result.products().getFirst();
    assertThat(product.quantity()).isEqualByComparingTo("2");
    assertThat(product.profit()).isEqualTo(2.0);
  }

  @Test
  @DisplayName("Fiado em aberto aparece descontando o que já foi devolvido; o pago não aparece")
  void openCredit() {
    Sale open = sale(0, item("p1", 3, 10.0, 6.0));
    open.setPaid(false);
    open.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CREDIARIO, 30.0))));
    open.registerReturn(
        new SaleReturnRequest(
            Map.of("p1", Quantity.of(1)), RefundMethod.DEBT_DEDUCTION, null, true),
        "r1",
        "u1",
        NOON);
    Sale paid = sale(0, item("p1", 1, 10.0, 6.0));
    paid.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CREDIARIO, 10.0))));

    assertThat(SalesResult.of(List.of(open, paid)).statement().openCredit()).isEqualTo(20.0);
  }

  @Test
  @DisplayName("Avisa quanto da receita veio de produto sem custo")
  void revenueWithoutCost() {
    SalesResult result =
        SalesResult.of(List.of(sale(0, item("p1", 1, 10.0, 0), item("p2", 1, 30.0, 20.0))));

    assertThat(result.statement().revenueWithoutCost()).isEqualTo(10.0);
    assertThat(result.products())
        .filteredOn(ProductResult::withoutCost)
        .extracting(ProductResult::productId)
        .containsExactly("p1");
  }

  @Test
  @DisplayName("O lucro dos produtos soma o lucro bruto do demonstrativo")
  void productsAddUpToStatement() {
    SalesResult result =
        SalesResult.of(
            List.of(
                sale(3.33, item("p1", 3, 9.99, 4.21), item("p2", 1, 0.99, 0.5)),
                sale(0.01, item("p2", 7, 0.99, 0.5), item("p3", 2, 15.49, 16.0))));

    assertThat(Money.sum(result.products().stream().map(ProductResult::profit)))
        .isEqualTo(result.statement().grossProfit());
    assertThat(Money.sum(result.products().stream().map(ProductResult::revenue)))
        .isEqualTo(result.statement().netRevenue());
  }

  @Test
  @DisplayName("A vai até 80%, B até 95% e C é o resto; quem cruza o limite fica na classe de cima")
  void abcLimits() {
    List<ProductResult> classified =
        AbcCurve.classify(
            List.of(
                product("d", 5, 1),
                product("a", 50, 10),
                product("c", 15, 2),
                product("b", 30, 4)));

    assertThat(classified).extracting(ProductResult::productId).containsExactly("a", "b", "c", "d");
    assertThat(classified)
        .extracting(ProductResult::revenueClass)
        .containsExactly(AbcClass.A, AbcClass.A, AbcClass.B, AbcClass.C);
  }

  @Test
  @DisplayName("A curva por lucro é outra: campeão de venda sem lucro vai para C")
  void abcByProfit() {
    List<ProductResult> classified =
        AbcCurve.classify(
            List.of(product("cerveja", 900, 0), product("gelo", 80, 60), product("pao", 20, -5)));

    assertThat(classified)
        .extracting(ProductResult::profitClass)
        .containsExactly(AbcClass.C, AbcClass.A, AbcClass.C);
    assertThat(classified.getFirst().revenueClass()).isEqualTo(AbcClass.A);
  }

  @Test
  @DisplayName("Um produto só é sempre A")
  void singleProduct() {
    assertThat(AbcCurve.classify(List.of(product("a", 1, 1))).getFirst().revenueClass())
        .isEqualTo(AbcClass.A);
  }
}
