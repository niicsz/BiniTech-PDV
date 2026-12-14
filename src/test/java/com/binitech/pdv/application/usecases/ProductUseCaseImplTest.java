package com.binitech.pdv.application.usecases;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.enums.Role;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductUseCaseImplTest {

  @Mock private ProductRepositoryPort productRepository;

  private ProductUseCaseImpl productUseCase;

  @BeforeEach
  void setUp() {
    productUseCase = new ProductUseCaseImpl(productRepository);
  }

  private Product createProduct(String id, String barcode, String userId, String tenantId) {
    Product p = new Product();
    p.setId(id);
    p.setBarcode(barcode);
    p.setDescription("Produto " + id);
    p.setPrice(10.0);
    p.setCostPrice(5.0);
    p.setStockQuantity(Quantity.of(100));
    p.setUserId(userId);
    p.setTenantId(tenantId);
    p.setActive(true);
    p.setCategory("GERAL");
    return p;
  }

  @Nested
  @DisplayName("createProduct")
  class CreateProductTests {

    @Test
    @DisplayName("Deve criar produto com sucesso")
    void createProduct_withValidData_shouldSave() {
      Product product = createProduct(null, "123456", null, null);
      when(productRepository.existsByBarcodeAndTenantId("123456", "tenant1")).thenReturn(false);
      when(productRepository.save(any(Product.class)))
          .thenAnswer(
              inv -> {
                Product p = inv.getArgument(0);
                p.setId("generated-id");
                return p;
              });

      Product result = productUseCase.createProduct(product, "user1", "tenant1");

      assertNotNull(result.getId());
      assertTrue(result.isActive());
      assertEquals("user1", result.getUserId());
      assertEquals("tenant1", result.getTenantId());
      verify(productRepository).save(product);
    }

    @Test
    @DisplayName("Deve lançar BusinessException para barcode duplicado no tenant")
    void createProduct_withDuplicateBarcode_shouldThrow() {
      Product product = createProduct(null, "123456", null, null);
      when(productRepository.existsByBarcodeAndTenantId("123456", "tenant1")).thenReturn(true);

      BusinessException ex =
          assertThrows(
              BusinessException.class,
              () -> productUseCase.createProduct(product, "user1", "tenant1"));

      assertTrue(ex.getMessage().contains("código de barras"));
      verify(productRepository, never()).save(any());
    }
  }

  @Nested
  @DisplayName("updateProduct")
  class UpdateProductTests {

    @Test
    @DisplayName("Atualização sem a marca de encomenda mantém a que já estava salva")
    void updateProduct_withoutPreorder_shouldKeepCurrent() {
      Product existing = createProduct("p1", "111", "user1", "tenant1");
      existing.setPreorder(true);
      Product changes = createProduct(null, "111", null, null);
      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));
      when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

      assertTrue(
          productUseCase
              .updateProduct("p1", changes, "user1", "tenant1", Role.OPERATOR, null)
              .acceptsPreorder());

      changes.setPreorder(false);
      assertFalse(
          productUseCase
              .updateProduct("p1", changes, "user1", "tenant1", Role.OPERATOR, null)
              .acceptsPreorder());
    }

    @Test
    @DisplayName("Owner deve atualizar produto com sucesso")
    void updateProduct_byOwner_shouldSucceed() {
      Product existing = createProduct("p1", "111", "user1", "tenant1");
      Product updated = createProduct(null, "111", null, null);
      updated.setDescription("Atualizado");
      updated.setClassTrib("200003");
      updated.setSimplesActivity("02");

      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));
      when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

      Product result =
          productUseCase.updateProduct("p1", updated, "user1", "tenant1", Role.OPERATOR, null);

      assertEquals("Atualizado", result.getDescription());
      assertEquals("200003", result.getClassTrib());
      assertEquals("02", result.getSimplesActivity());
    }

    @Test
    @DisplayName("TENANT_ADMIN deve atualizar produto de outro usuário do mesmo tenant")
    void updateProduct_byTenantAdmin_shouldSucceed() {
      Product existing = createProduct("p1", "111", "user2", "tenant1");
      Product updated = createProduct(null, "111", null, null);

      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));
      when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

      assertDoesNotThrow(
          () ->
              productUseCase.updateProduct(
                  "p1", updated, "admin1", "tenant1", Role.TENANT_ADMIN, null));
    }

    @Test
    @DisplayName("Não-owner não-privilegiado deve lançar BusinessException")
    void updateProduct_byNonOwner_shouldThrow() {
      Product existing = createProduct("p1", "111", "user1", "tenant1");
      Product updated = createProduct(null, "111", null, null);

      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));

      PermissionDeniedException ex =
          assertThrows(
              PermissionDeniedException.class,
              () ->
                  productUseCase.updateProduct(
                      "p1", updated, "user2", "tenant1", Role.OPERATOR, null));

      assertTrue(ex.getMessage().contains("permissão"));
    }

    @Test
    @DisplayName("Produto de outro tenant deve lançar ResourceNotFoundException")
    void updateProduct_crossTenant_shouldThrow() {
      Product existing = createProduct("p1", "111", "user1", "tenant2");
      Product updated = createProduct(null, "111", null, null);

      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));

      assertThrows(
          ResourceNotFoundException.class,
          () -> productUseCase.updateProduct("p1", updated, "user1", "tenant1", Role.ADMIN, null));
    }

    @Test
    @DisplayName("Deve lançar exceção ao trocar barcode para um duplicado no tenant")
    void updateProduct_withDuplicateBarcode_shouldThrow() {
      Product existing = createProduct("p1", "111", "user1", "tenant1");
      Product updated = createProduct(null, "222", null, null);

      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));
      when(productRepository.existsByBarcodeAndTenantId("222", "tenant1")).thenReturn(true);

      BusinessException ex =
          assertThrows(
              BusinessException.class,
              () ->
                  productUseCase.updateProduct(
                      "p1", updated, "user1", "tenant1", Role.OPERATOR, null));

      assertTrue(ex.getMessage().contains("código de barras"));
    }

    @Test
    @DisplayName("Produto inexistente deve lançar ResourceNotFoundException")
    void updateProduct_withNonExistentProduct_shouldThrow() {
      when(productRepository.findById("p999")).thenReturn(Optional.empty());

      assertThrows(
          ResourceNotFoundException.class,
          () ->
              productUseCase.updateProduct(
                  "p999", new Product(), "user1", "tenant1", Role.OPERATOR, null));
    }

    @Test
    @DisplayName("activeOverride deve alterar status active")
    void updateProduct_withActiveOverride_shouldChangeActive() {
      Product existing = createProduct("p1", "111", "user1", "tenant1");
      existing.setActive(true);
      Product updated = createProduct(null, "111", null, null);

      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));
      when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

      Product result =
          productUseCase.updateProduct("p1", updated, "user1", "tenant1", Role.OPERATOR, false);

      assertFalse(result.isActive());
    }
  }

  @Nested
  @DisplayName("deactivateProduct")
  class DeactivateProductTests {

    @Test
    @DisplayName("Owner deve desativar produto com sucesso")
    void deactivateProduct_byOwner_shouldSetInactive() {
      Product existing = createProduct("p1", "111", "user1", "tenant1");
      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));
      when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

      productUseCase.deactivateProduct("p1", "user1", "tenant1", Role.OPERATOR);

      assertFalse(existing.isActive());
      verify(productRepository).save(existing);
    }

    @Test
    @DisplayName("Não-owner não-privilegiado deve lançar BusinessException")
    void deactivateProduct_byNonOwner_shouldThrow() {
      Product existing = createProduct("p1", "111", "user1", "tenant1");
      when(productRepository.findById("p1")).thenReturn(Optional.of(existing));

      assertThrows(
          PermissionDeniedException.class,
          () -> productUseCase.deactivateProduct("p1", "user2", "tenant1", Role.OPERATOR));
    }

    @Test
    @DisplayName("Produto inexistente deve lançar ResourceNotFoundException")
    void deactivateProduct_nonExistent_shouldThrow() {
      when(productRepository.findById("p999")).thenReturn(Optional.empty());

      assertThrows(
          ResourceNotFoundException.class,
          () -> productUseCase.deactivateProduct("p999", "user1", "tenant1", Role.OPERATOR));
    }
  }

  @Nested
  @DisplayName("findById")
  class FindByIdTests {

    @Test
    @DisplayName("Deve encontrar produto do tenant")
    void findById_sameTenant_shouldReturn() {
      Product product = createProduct("p1", "111", "user1", "tenant1");
      when(productRepository.findById("p1")).thenReturn(Optional.of(product));

      Product result = productUseCase.findById("p1", "tenant1");

      assertEquals("p1", result.getId());
    }

    @Test
    @DisplayName("Produto de outro tenant deve lançar ResourceNotFoundException")
    void findById_crossTenant_shouldThrow() {
      Product product = createProduct("p1", "111", "user1", "tenant2");
      when(productRepository.findById("p1")).thenReturn(Optional.of(product));

      assertThrows(ResourceNotFoundException.class, () -> productUseCase.findById("p1", "tenant1"));
    }

    @Test
    @DisplayName("Produto inexistente deve lançar ResourceNotFoundException")
    void findById_nonExistent_shouldThrow() {
      when(productRepository.findById("p999")).thenReturn(Optional.empty());

      assertThrows(
          ResourceNotFoundException.class, () -> productUseCase.findById("p999", "tenant1"));
    }
  }

  @Nested
  @DisplayName("findByBarcode")
  class FindByBarcodeTests {

    @Test
    @DisplayName("Deve encontrar produto pelo barcode no tenant")
    void findByBarcode_shouldReturn() {
      Product product = createProduct("p1", "111", "user1", "tenant1");
      when(productRepository.findByBarcodeAndTenantId("111", "tenant1"))
          .thenReturn(Optional.of(product));

      Product result = productUseCase.findByBarcode("111", "tenant1");

      assertEquals("p1", result.getId());
    }

    @Test
    @DisplayName("Barcode inexistente deve lançar ResourceNotFoundException")
    void findByBarcode_nonExistent_shouldThrow() {
      when(productRepository.findByBarcodeAndTenantId("999", "tenant1"))
          .thenReturn(Optional.empty());

      assertThrows(
          ResourceNotFoundException.class, () -> productUseCase.findByBarcode("999", "tenant1"));
    }
  }

  @Nested
  @DisplayName("listAll")
  class ListAllTests {

    @Test
    @DisplayName("Deve listar produtos do tenant")
    void listAll_shouldReturnTenantProducts() {
      List<Product> tenantProducts =
          List.of(
              createProduct("p1", "111", "user1", "tenant1"),
              createProduct("p2", "222", "user2", "tenant1"));
      when(productRepository.findAllByTenantId("tenant1", 0, 100)).thenReturn(tenantProducts);

      List<Product> result = productUseCase.listAll("tenant1");

      assertEquals(2, result.size());
      verify(productRepository).findAllByTenantId("tenant1", 0, 100);
    }
  }
}
