package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PromotionRepositoryPort;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.enums.ProductUnit;
import com.binitech.pdv.utils.enums.PromotionKind;
import com.binitech.pdv.utils.enums.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PromotionUseCaseImplTest {

  private static final Instant NOW = Instant.parse("2026-12-15T15:00:00Z");

  @Mock private PromotionRepositoryPort promotions;
  @Mock private ProductRepositoryPort products;

  private PromotionUseCaseImpl useCase;

  @BeforeEach
  void setUp() {
    useCase = new PromotionUseCaseImpl(promotions, products, Clock.fixed(NOW, ZoneOffset.UTC));
    lenient().when(promotions.save(any(Promotion.class))).thenAnswer(inv -> inv.getArgument(0));
    lenient()
        .when(products.findById("p1"))
        .thenReturn(Optional.of(product("p1", "t1", ProductUnit.UN)));
    lenient()
        .when(products.findById("kg"))
        .thenReturn(Optional.of(product("kg", "t1", ProductUnit.KG)));
    lenient()
        .when(products.findById("outra"))
        .thenReturn(Optional.of(product("outra", "t2", ProductUnit.UN)));
  }

  private static Product product(String id, String tenantId, ProductUnit unit) {
    Product product = new Product();
    product.setId(id);
    product.setDescription("Produto " + id);
    product.setPrice(10.0);
    product.setUnit(unit);
    product.setTenantId(tenantId);
    return product;
  }

  private static Promotion changes(PromotionKind kind, String... productIds) {
    Promotion promotion = new Promotion();
    promotion.setName("  Quarta verde  ");
    promotion.setKind(kind);
    promotion.setProductIds(List.of(productIds));
    promotion.setPrice(8.0);
    promotion.setPercent(15);
    promotion.setBuyQuantity(3);
    promotion.setPayQuantity(2);
    promotion.setActive(true);
    return promotion;
  }

  @Test
  @DisplayName("Administrador cria promoção que começa agora e guarda só o campo do tipo escolhido")
  void createsPromotion() {
    Promotion saved =
        useCase.savePromotion(
            "t1", null, changes(PromotionKind.PERCENT_OFF, "p1", "p1"), Role.TENANT_ADMIN);

    assertThat(saved.getId()).isNotBlank();
    assertThat(saved.getTenantId()).isEqualTo("t1");
    assertThat(saved.getName()).isEqualTo("Quarta verde");
    assertThat(saved.getProductIds()).containsExactly("p1");
    assertThat(saved.getStartsAt()).isEqualTo(NOW);
    assertThat(saved.getPercent()).isEqualTo(15);
    assertThat(saved.getPrice()).isZero();
    assertThat(saved.getBuyQuantity()).isZero();
  }

  @Test
  @DisplayName("Operador de caixa não cria promoção")
  void cashierCannotCreate() {
    assertThatThrownBy(
            () ->
                useCase.savePromotion(
                    "t1", null, changes(PromotionKind.PERCENT_OFF, "p1"), Role.OPERATOR))
        .isInstanceOf(PermissionDeniedException.class);
    verify(promotions, never()).save(any());
  }

  @Test
  @DisplayName("Produto de outra loja não entra na promoção")
  void rejectsOtherTenantProduct() {
    assertThatThrownBy(
            () ->
                useCase.savePromotion(
                    "t1", null, changes(PromotionKind.PERCENT_OFF, "outra"), Role.TENANT_ADMIN))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("não foi encontrado");
  }

  @Test
  @DisplayName("Leve e pague recusa produto vendido por peso")
  void buyAndPayRejectsWeight() {
    assertThatThrownBy(
            () ->
                useCase.savePromotion(
                    "t1", null, changes(PromotionKind.BUY_X_PAY_Y, "kg"), Role.TENANT_ADMIN))
        .hasMessageContaining("por unidade");
  }

  @Test
  @DisplayName("Preço promocional precisa ser menor que o preço normal")
  void fixedPriceMustBeLower() {
    Promotion changes = changes(PromotionKind.FIXED_PRICE, "p1");
    changes.setPrice(10.0);

    assertThatThrownBy(() -> useCase.savePromotion("t1", null, changes, Role.TENANT_ADMIN))
        .hasMessageContaining("menor que o preço normal");
  }

  @Test
  @DisplayName("Alterar promoção de outra loja dá não encontrada")
  void updateOtherTenant() {
    when(promotions.findById("x", "t1")).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                useCase.savePromotion(
                    "t1", "x", changes(PromotionKind.PERCENT_OFF, "p1"), Role.TENANT_ADMIN))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  @DisplayName("Limita a quantidade de promoções ativas por loja")
  void limitsActivePromotions() {
    List<Promotion> active = new ArrayList<>();
    IntStream.range(0, PromotionUseCaseImpl.MAX_ACTIVE)
        .forEach(
            i -> {
              Promotion p = changes(PromotionKind.PERCENT_OFF, "p1");
              p.setId("a" + i);
              active.add(p);
            });
    when(promotions.findByTenantId("t1")).thenReturn(active);

    assertThatThrownBy(
            () ->
                useCase.savePromotion(
                    "t1", null, changes(PromotionKind.PERCENT_OFF, "p1"), Role.TENANT_ADMIN))
        .hasMessageContaining("no máximo");
  }
}
