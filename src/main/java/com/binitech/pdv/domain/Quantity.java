package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.ProductUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.stream.Stream;

public final class Quantity {

  public static final int SCALE = 3;
  public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);

  private Quantity() {}

  public static BigDecimal of(long value) {
    return BigDecimal.valueOf(value).setScale(SCALE);
  }

  public static BigDecimal orZero(BigDecimal value) {
    return value == null ? ZERO : value.setScale(SCALE, RoundingMode.HALF_UP);
  }

  public static BigDecimal sum(Stream<BigDecimal> values) {
    return values.map(Quantity::orZero).reduce(ZERO, BigDecimal::add);
  }

  public static boolean isWhole(BigDecimal value) {
    return value != null && value.stripTrailingZeros().scale() <= 0;
  }

  public static BigDecimal require(BigDecimal value, ProductUnit unit, String description) {
    if (value == null || value.signum() <= 0) {
      throw new BusinessException(
          "Informe uma quantidade maior que zero para '" + description + "'.");
    }
    if (value.stripTrailingZeros().scale() > SCALE) {
      throw new BusinessException(
          "Use no máximo 3 casas decimais na quantidade de '" + description + "'.");
    }
    if (!ProductUnit.orDefault(unit).fractional() && !isWhole(value)) {
      throw new BusinessException(
          "'" + description + "' é vendido por unidade: use uma quantidade inteira.");
    }
    return value.setScale(SCALE, RoundingMode.UNNECESSARY);
  }

  public static BigDecimal requireStock(BigDecimal value, ProductUnit unit) {
    BigDecimal stock = value == null ? ZERO : value;
    if (stock.signum() < 0) {
      throw new BusinessException("O estoque não pode ser negativo.");
    }
    if (stock.stripTrailingZeros().scale() > SCALE) {
      throw new BusinessException("Use no máximo 3 casas decimais no estoque.");
    }
    if (!ProductUnit.orDefault(unit).fractional() && !isWhole(stock)) {
      throw new BusinessException(
          "Produto vendido por unidade precisa de estoque inteiro. Para frações, use a unidade KG.");
    }
    return stock.setScale(SCALE, RoundingMode.UNNECESSARY);
  }

  public static String format(BigDecimal value) {
    BigDecimal normalized = orZero(value).stripTrailingZeros();
    if (normalized.scale() < 0) {
      normalized = normalized.setScale(0);
    }
    return normalized.toPlainString().replace('.', ',');
  }
}
