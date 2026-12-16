package com.binitech.pdv.domain;

import java.util.List;
import java.util.function.Function;

public record IncomeStatement(
    int salesCount,
    double grossSales,
    double promotions,
    double discounts,
    double surcharges,
    double returns,
    double netRevenue,
    double costOfGoods,
    double returnLosses,
    double grossProfit,
    double openCredit,
    double revenueWithoutCost) {

  public static IncomeStatement sum(List<IncomeStatement> statements) {
    return new IncomeStatement(
        statements.stream().mapToInt(IncomeStatement::salesCount).sum(),
        total(statements, IncomeStatement::grossSales),
        total(statements, IncomeStatement::promotions),
        total(statements, IncomeStatement::discounts),
        total(statements, IncomeStatement::surcharges),
        total(statements, IncomeStatement::returns),
        total(statements, IncomeStatement::netRevenue),
        total(statements, IncomeStatement::costOfGoods),
        total(statements, IncomeStatement::returnLosses),
        total(statements, IncomeStatement::grossProfit),
        total(statements, IncomeStatement::openCredit),
        total(statements, IncomeStatement::revenueWithoutCost));
  }

  private static double total(
      List<IncomeStatement> statements, Function<IncomeStatement, Double> value) {
    return Money.sum(statements.stream().map(value));
  }
}
