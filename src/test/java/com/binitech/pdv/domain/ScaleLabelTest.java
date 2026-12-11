package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.pdv.utils.enums.ScaleLabelValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScaleLabelTest {

  private static ScaleSettings settings(int codeLength, ScaleLabelValue value) {
    return new ScaleSettings("t1", true, codeLength, value, null);
  }

  @Test
  @DisplayName("Etiqueta de preço com código de 4 dígitos")
  void priceLabel() {
    ScaleLabel label =
        ScaleLabel.parse("2012300019901", settings(4, ScaleLabelValue.PRICE)).orElseThrow();

    assertThat(label.productCode()).isEqualTo("0123");
    assertThat(label.codeWithoutLeadingZeros()).isEqualTo("123");
    assertThat(label.value()).isEqualByComparingTo("19.90");
    assertThat(label.valueType()).isEqualTo(ScaleLabelValue.PRICE);
  }

  @Test
  @DisplayName("Etiqueta de peso com código de 5 dígitos traz o peso em gramas")
  void weightLabel() {
    ScaleLabel label =
        ScaleLabel.parse("2004560003509", settings(5, ScaleLabelValue.WEIGHT)).orElseThrow();

    assertThat(label.productCode()).isEqualTo("00456");
    assertThat(label.value()).isEqualByComparingTo("0.350");
  }

  @Test
  @DisplayName("Código de 6 dígitos deixa 5 para o valor")
  void sixDigitCode() {
    ScaleLabel label =
        ScaleLabel.parse("2123456019902", settings(6, ScaleLabelValue.PRICE)).orElseThrow();

    assertThat(label.productCode()).isEqualTo("123456");
    assertThat(label.value()).isEqualByComparingTo("19.90");
  }

  @Test
  @DisplayName("Ignora etiqueta com a loja sem balança, dígito errado, sem o 2 ou valor zero")
  void rejectsWhatIsNotAScaleLabel() {
    ScaleSettings on = settings(4, ScaleLabelValue.PRICE);
    assertThat(ScaleLabel.parse("2012300019901", ScaleSettings.defaults("t1"))).isEmpty();
    assertThat(ScaleLabel.parse("2012300019902", on)).isEmpty();
    assertThat(ScaleLabel.parse("7891234567895", on)).isEmpty();
    assertThat(ScaleLabel.parse("2012300000008", on)).isEmpty();
    assertThat(ScaleLabel.parse("20123", on)).isEmpty();
    assertThat(ScaleLabel.parse(null, on)).isEmpty();
  }
}
