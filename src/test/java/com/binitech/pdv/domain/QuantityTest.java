package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.ProductUnit;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class QuantityTest {

  @Test
  @DisplayName("Produto em KG aceita fração com até 3 casas e normaliza a escala")
  void kgAcceptsFractions() {
    assertThat(Quantity.require(new BigDecimal("0.35"), ProductUnit.KG, "Queijo"))
        .isEqualTo(new BigDecimal("0.350"));
  }

  @Test
  @DisplayName("Produto por unidade só aceita quantidade inteira")
  void unitRejectsFractions() {
    BigDecimal fraction = new BigDecimal("1.5");
    assertThatThrownBy(() -> Quantity.require(fraction, ProductUnit.UN, "Refri"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("vendido por unidade");
    assertThat(Quantity.require(new BigDecimal("2.000"), ProductUnit.UN, "Refri"))
        .isEqualTo(new BigDecimal("2.000"));
  }

  @Test
  @DisplayName("Quantidade zero, negativa ou com mais de 3 casas é recusada")
  void rejectsInvalidQuantities() {
    assertThatThrownBy(() -> Quantity.require(BigDecimal.ZERO, ProductUnit.KG, "Queijo"))
        .isInstanceOf(BusinessException.class);
    BigDecimal negative = new BigDecimal("-1");
    BigDecimal tooPrecise = new BigDecimal("0.3505");
    assertThatThrownBy(() -> Quantity.require(negative, ProductUnit.KG, "Queijo"))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> Quantity.require(null, ProductUnit.KG, "Queijo"))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> Quantity.require(tooPrecise, ProductUnit.KG, "Queijo"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("3 casas");
  }

  @Test
  @DisplayName("Estoque fracionado só para KG e nunca negativo")
  void stockRules() {
    assertThat(Quantity.requireStock(new BigDecimal("12.5"), ProductUnit.KG))
        .isEqualTo(new BigDecimal("12.500"));
    assertThat(Quantity.requireStock(null, ProductUnit.UN)).isEqualTo(Quantity.ZERO);
    BigDecimal fraction = new BigDecimal("1.5");
    BigDecimal negative = new BigDecimal("-1");
    assertThatThrownBy(() -> Quantity.requireStock(fraction, ProductUnit.UN))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("KG");
    assertThatThrownBy(() -> Quantity.requireStock(negative, ProductUnit.KG))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("Formata sem zeros à direita e com vírgula")
  void formats() {
    assertThat(Quantity.format(new BigDecimal("0.350"))).isEqualTo("0,35");
    assertThat(Quantity.format(new BigDecimal("10.000"))).isEqualTo("10");
    assertThat(Quantity.format(null)).isEqualTo("0");
  }

  @Test
  @DisplayName("Preço vezes quantidade fracionada arredonda no centavo")
  void moneyTimesFraction() {
    assertThat(Money.multiply(39.90, new BigDecimal("0.350"))).isEqualTo(13.97);
    assertThat(Money.multiply(10.00, new BigDecimal("1.255"))).isEqualTo(12.55);
  }
}
