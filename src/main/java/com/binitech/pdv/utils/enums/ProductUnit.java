package com.binitech.pdv.utils.enums;

public enum ProductUnit {
  UN,
  KG;

  public boolean fractional() {
    return this == KG;
  }

  public static ProductUnit orDefault(ProductUnit unit) {
    return unit == null ? UN : unit;
  }
}
