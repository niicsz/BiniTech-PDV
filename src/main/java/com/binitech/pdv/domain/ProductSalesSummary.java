package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.ProductUnit;
import java.math.BigDecimal;

public record ProductSalesSummary(
    String productId,
    String productDescription,
    BigDecimal quantity,
    ProductUnit unit,
    double totalAmount,
    double averagePrice) {}
