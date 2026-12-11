package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ScaleSettingsRepositoryPort;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.ScaleLabelMatch;
import com.binitech.pdv.domain.ScaleSettings;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.enums.ProductUnit;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.ScaleLabelValue;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ProductScaleLabelTest {

  private final ProductRepositoryPort products = mock(ProductRepositoryPort.class);
  private final ScaleSettingsRepositoryPort settings = mock(ScaleSettingsRepositoryPort.class);
  private final ProductUseCaseImpl useCase = new ProductUseCaseImpl(products, null, settings);

  private void scale(int codeLength, ScaleLabelValue value) {
    when(settings.findByTenantId("t1"))
        .thenReturn(Optional.of(new ScaleSettings("t1", true, codeLength, value, null)));
  }

  private static Product product(String barcode, ProductUnit unit, double price) {
    Product p = new Product();
    p.setId("p-" + barcode);
    p.setBarcode(barcode);
    p.setDescription("Queijo minas");
    p.setTenantId("t1");
    p.setUnit(unit);
    p.setPrice(price);
    return p;
  }

  @Test
  @DisplayName("Etiqueta de preço vira peso pelo preço do quilo")
  void priceLabelBecomesWeight() {
    scale(4, ScaleLabelValue.PRICE);
    when(products.findByBarcodeAndTenantId("0123", "t1")).thenReturn(Optional.empty());
    when(products.findByBarcodeAndTenantId("123", "t1"))
        .thenReturn(Optional.of(product("123", ProductUnit.KG, 39.80)));

    ScaleLabelMatch match = useCase.findByScaleLabel("2012300019901", "t1");

    assertThat(match.product().getBarcode()).isEqualTo("123");
    assertThat(match.quantity()).isEqualTo(new BigDecimal("0.500"));
    assertThat(match.label().value()).isEqualByComparingTo("19.90");
  }

  @Test
  @DisplayName("Etiqueta de peso usa o peso direto")
  void weightLabel() {
    scale(5, ScaleLabelValue.WEIGHT);
    when(products.findByBarcodeAndTenantId("00456", "t1"))
        .thenReturn(Optional.of(product("00456", ProductUnit.KG, 59.90)));

    ScaleLabelMatch match = useCase.findByScaleLabel("2004560003509", "t1");

    assertThat(match.quantity()).isEqualTo(new BigDecimal("0.350"));
  }

  @Test
  @DisplayName("Produto por unidade não aceita etiqueta de balança")
  void unitProductRejected() {
    scale(4, ScaleLabelValue.PRICE);
    when(products.findByBarcodeAndTenantId("0123", "t1"))
        .thenReturn(Optional.of(product("0123", ProductUnit.UN, 5.00)));

    assertThatThrownBy(() -> useCase.findByScaleLabel("2012300019901", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("KG");
  }

  @Test
  @DisplayName("Sem produto com o código da balança, explica o que cadastrar")
  void unknownCode() {
    scale(4, ScaleLabelValue.PRICE);
    when(products.findByBarcodeAndTenantId(any(), any())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.findByScaleLabel("2012300019901", "t1"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("123");
  }

  @Test
  @DisplayName("Loja sem etiqueta configurada não reconhece o código")
  void disabled() {
    when(settings.findByTenantId("t1")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.findByScaleLabel("2012300019901", "t1"))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  @DisplayName("Só o administrador altera a etiqueta e o tamanho do código é validado")
  void updateRules() {
    ScaleSettings requested = new ScaleSettings(null, true, 5, ScaleLabelValue.WEIGHT, null);
    assertThatThrownBy(() -> useCase.updateScaleSettings(requested, "t1", Role.OPERATOR))
        .isInstanceOf(PermissionDeniedException.class);
    assertThatThrownBy(
            () ->
                useCase.updateScaleSettings(
                    new ScaleSettings(null, true, 7, ScaleLabelValue.WEIGHT, null),
                    "t1",
                    Role.TENANT_ADMIN))
        .isInstanceOf(BusinessException.class);
    verify(settings, never()).save(any());

    when(settings.save(any())).thenAnswer(inv -> inv.getArgument(0));
    ScaleSettings saved = useCase.updateScaleSettings(requested, "t1", Role.TENANT_ADMIN);
    assertThat(saved.tenantId()).isEqualTo("t1");
    assertThat(saved.codeLength()).isEqualTo(5);
    assertThat(saved.updatedAt()).isNotNull();
  }

  @Test
  @DisplayName("Cadastro: estoque fracionado só em KG")
  void stockByUnit() {
    when(products.existsByBarcodeAndTenantId(any(), any())).thenReturn(false);
    when(products.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Product kg = product("777", ProductUnit.KG, 39.90);
    kg.setStockQuantity(new BigDecimal("12.5"));
    assertThat(useCase.createProduct(kg, "u1", "t1").getStockQuantity())
        .isEqualTo(new BigDecimal("12.500"));

    Product un = product("778", ProductUnit.UN, 5.00);
    un.setStockQuantity(new BigDecimal("1.5"));
    assertThatThrownBy(() -> useCase.createProduct(un, "u1", "t1"))
        .isInstanceOf(BusinessException.class);

    Product noUnit = product("779", null, 5.00);
    noUnit.setStockQuantity(new BigDecimal("3"));
    assertThat(useCase.createProduct(noUnit, "u1", "t1").getUnit()).isEqualTo(ProductUnit.UN);
  }

  @Test
  @DisplayName("Edição sem unidade mantém a unidade atual do produto")
  void updateKeepsUnitWhenMissing() {
    Product existing = product("777", ProductUnit.KG, 39.90);
    existing.setUserId("u1");
    existing.setStockQuantity(new BigDecimal("2.5"));
    when(products.findById("p-777")).thenReturn(Optional.of(existing));
    when(products.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Product changes = product("777", null, 41.90);
    changes.setStockQuantity(new BigDecimal("3.25"));
    Product updated = useCase.updateProduct("p-777", changes, "u1", "t1", Role.TENANT_ADMIN, null);

    assertThat(updated.getUnit()).isEqualTo(ProductUnit.KG);
    assertThat(updated.getStockQuantity()).isEqualTo(new BigDecimal("3.250"));
    assertThat(updated.getPrice()).isEqualTo(41.90);
  }
}
