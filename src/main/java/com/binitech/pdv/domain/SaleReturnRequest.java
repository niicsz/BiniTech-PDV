package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.RefundMethod;
import java.math.BigDecimal;
import java.util.Map;

public record SaleReturnRequest(
    Map<String, BigDecimal> quantities,
    RefundMethod refundMethod,
    String reason,
    boolean restock,
    String customerId) {

  public SaleReturnRequest(
      Map<String, BigDecimal> quantities,
      RefundMethod refundMethod,
      String reason,
      boolean restock) {
    this(quantities, refundMethod, reason, restock, null);
  }
}
