package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.ScaleLabelValue;
import java.time.LocalDateTime;

public record ScaleSettings(
    String tenantId,
    boolean enabled,
    int codeLength,
    ScaleLabelValue valueType,
    LocalDateTime updatedAt) {

  public static final int MIN_CODE_LENGTH = 4;
  public static final int MAX_CODE_LENGTH = 6;
  public static final int DEFAULT_CODE_LENGTH = 4;

  public static ScaleSettings defaults(String tenantId) {
    return new ScaleSettings(tenantId, false, DEFAULT_CODE_LENGTH, ScaleLabelValue.PRICE, null);
  }

  public ScaleSettings validated() {
    if (codeLength < MIN_CODE_LENGTH || codeLength > MAX_CODE_LENGTH) {
      throw new BusinessException("O código do produto na etiqueta deve ter de 4 a 6 dígitos.");
    }
    if (valueType == null) {
      throw new BusinessException("Informe se a etiqueta traz o preço ou o peso.");
    }
    return this;
  }
}
