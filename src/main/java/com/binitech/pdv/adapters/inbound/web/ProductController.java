package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.ProductsApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.CreateProductDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ProductDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ScaleLabelMatchDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ScaleSettingsDTO;
import com.binitech.pdv.adapters.inbound.web.mapper.WebMapper;
import com.binitech.pdv.application.ports.inbound.ProductUseCasePort;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.ScaleLabelMatch;
import com.binitech.pdv.domain.ScaleSettings;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.ScaleLabelValue;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProductController implements ProductsApi {

  private static final Logger log = LoggerFactory.getLogger(ProductController.class);

  private final ProductUseCasePort productUseCase;
  private final WebMapper webMapper;
  private final AuthenticatedUserProvider userProvider;

  public ProductController(
      ProductUseCasePort productUseCase,
      WebMapper webMapper,
      AuthenticatedUserProvider userProvider) {
    this.productUseCase = productUseCase;
    this.webMapper = webMapper;
    this.userProvider = userProvider;
  }

  @Override
  public ResponseEntity<List<ProductDTO>> listProducts(Integer page, Integer size) {
    if (log.isDebugEnabled()) {
      log.debug("Listando produtos para role={}", userProvider.getUserRole());
    }
    List<Product> products = productUseCase.listAll(userProvider.getTenantId(), page, size);
    if (log.isDebugEnabled()) {
      log.debug("Retornando {} produto(s)", products.size());
    }
    return ResponseEntity.ok(webMapper.toProductDtoList(products));
  }

  @Override
  public ResponseEntity<ProductDTO> createProduct(CreateProductDTO createProductDTO) {
    if (log.isInfoEnabled()) {
      log.info("Criando produto: barcode={}", createProductDTO.getBarcode());
    }
    Product product = webMapper.toDomain(createProductDTO);
    Product created =
        productUseCase.createProduct(product, userProvider.getUserId(), userProvider.getTenantId());
    if (log.isInfoEnabled()) {
      log.info(
          "Produto criado com sucesso: id={} barcode={}",
          LogSanitizer.maskId(created.getId()),
          created.getBarcode());
    }
    return ResponseEntity.status(HttpStatus.CREATED).body(webMapper.toDto(created));
  }

  @Override
  public ResponseEntity<ProductDTO> getProductById(String id) {
    if (log.isDebugEnabled()) {
      log.debug("Buscando produto por id={}", LogSanitizer.maskId(id));
    }
    Product product = productUseCase.findById(id, userProvider.getTenantId());
    if (log.isDebugEnabled()) {
      log.debug("Produto encontrado: id={}", LogSanitizer.maskId(product.getId()));
    }
    return ResponseEntity.ok(webMapper.toDto(product));
  }

  @Override
  public ResponseEntity<ProductDTO> updateProduct(String id, CreateProductDTO createProductDTO) {
    if (log.isInfoEnabled()) {
      log.info("Atualizando produto id={}", LogSanitizer.maskId(id));
    }
    Product product = webMapper.toDomain(createProductDTO);
    Product updated =
        productUseCase.updateProduct(
            id,
            product,
            userProvider.getUserId(),
            userProvider.getTenantId(),
            userProvider.getUserRole(),
            createProductDTO.getActive());
    if (log.isInfoEnabled()) {
      log.info("Produto atualizado com sucesso: id={}", LogSanitizer.maskId(updated.getId()));
    }
    return ResponseEntity.ok(webMapper.toDto(updated));
  }

  @Override
  public ResponseEntity<Void> deactivateProduct(String id) {
    if (log.isInfoEnabled()) {
      log.info("Desativando produto id={}", LogSanitizer.maskId(id));
    }
    productUseCase.deactivateProduct(
        id, userProvider.getUserId(), userProvider.getTenantId(), userProvider.getUserRole());
    if (log.isInfoEnabled()) {
      log.info("Produto desativado com sucesso: id={}", LogSanitizer.maskId(id));
    }
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<ProductDTO> getProductByBarcode(String barcode) {
    log.debug("Buscando produto por barcode={}", barcode);
    Product product = productUseCase.findByBarcode(barcode, userProvider.getTenantId());
    if (log.isDebugEnabled()) {
      log.debug("Produto encontrado por barcode: id={}", LogSanitizer.maskId(product.getId()));
    }
    return ResponseEntity.ok(webMapper.toDto(product));
  }

  @Override
  public ResponseEntity<ScaleSettingsDTO> getScaleSettings() {
    return ResponseEntity.ok(toDto(productUseCase.scaleSettings(userProvider.getTenantId())));
  }

  @Override
  public ResponseEntity<ScaleSettingsDTO> updateScaleSettings(ScaleSettingsDTO scaleSettingsDTO) {
    ScaleSettings requested =
        new ScaleSettings(
            userProvider.getTenantId(),
            Boolean.TRUE.equals(scaleSettingsDTO.getEnabled()),
            scaleSettingsDTO.getCodeLength() == null ? 0 : scaleSettingsDTO.getCodeLength(),
            scaleSettingsDTO.getValueType() == null
                ? null
                : ScaleLabelValue.valueOf(scaleSettingsDTO.getValueType().getValue()),
            null);
    ScaleSettings saved =
        productUseCase.updateScaleSettings(
            requested, userProvider.getTenantId(), userProvider.getUserRole());
    return ResponseEntity.ok(toDto(saved));
  }

  @Override
  public ResponseEntity<ScaleLabelMatchDTO> getProductByScaleLabel(String barcode) {
    ScaleLabelMatch match = productUseCase.findByScaleLabel(barcode, userProvider.getTenantId());
    return ResponseEntity.ok(
        new ScaleLabelMatchDTO()
            .product(webMapper.toDto(match.product()))
            .quantity(match.quantity())
            .valueType(ScaleLabelMatchDTO.ValueTypeEnum.fromValue(match.label().valueType().name()))
            .labelValue(match.label().value()));
  }

  private static ScaleSettingsDTO toDto(ScaleSettings settings) {
    return new ScaleSettingsDTO()
        .enabled(settings.enabled())
        .codeLength(settings.codeLength())
        .valueType(ScaleSettingsDTO.ValueTypeEnum.fromValue(settings.valueType().name()));
  }
}
