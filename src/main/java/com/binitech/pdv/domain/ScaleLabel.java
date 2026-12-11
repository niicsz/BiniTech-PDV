package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.ScaleLabelValue;
import java.math.BigDecimal;
import java.util.Optional;

public record ScaleLabel(String productCode, ScaleLabelValue valueType, BigDecimal value) {

  private static final int EAN13_LENGTH = 13;
  private static final char SCALE_PREFIX = '2';

  public static boolean looksLikeScaleLabel(String barcode) {
    return barcode != null
        && barcode.length() == EAN13_LENGTH
        && barcode.charAt(0) == SCALE_PREFIX
        && barcode.chars().allMatch(Character::isDigit);
  }

  public static Optional<ScaleLabel> parse(String barcode, ScaleSettings settings) {
    if (settings == null
        || !settings.enabled()
        || !looksLikeScaleLabel(barcode)
        || !Barcode.isValid(barcode)) {
      return Optional.empty();
    }
    int codeEnd = 1 + settings.codeLength();
    String code = barcode.substring(1, codeEnd);
    BigDecimal raw = new BigDecimal(barcode.substring(codeEnd, EAN13_LENGTH - 1));
    BigDecimal value =
        settings.valueType() == ScaleLabelValue.WEIGHT
            ? raw.movePointLeft(3)
            : raw.movePointLeft(2);
    if (value.signum() <= 0) {
      return Optional.empty();
    }
    return Optional.of(new ScaleLabel(code, settings.valueType(), value));
  }

  public String codeWithoutLeadingZeros() {
    String stripped = productCode.replaceFirst("^0+", "");
    return stripped.isEmpty() ? "0" : stripped;
  }
}
