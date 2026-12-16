package com.binitech.pdv.domain;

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
    double revenueWithoutCost) {}
