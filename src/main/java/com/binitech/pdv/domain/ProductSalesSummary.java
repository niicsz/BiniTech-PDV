package com.binitech.pdv.domain;

public record ProductSalesSummary(
    String productId,
    String productDescription,
    int quantity,
    double totalAmount,
    double averagePrice) {}
