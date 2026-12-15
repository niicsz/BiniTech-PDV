package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.PromotionUseCasePort;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PromotionRepositoryPort;
import com.binitech.pdv.domain.Money;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.ProductUnit;
import com.binitech.pdv.utils.enums.PromotionKind;
import com.binitech.pdv.utils.enums.Role;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PromotionUseCaseImpl implements PromotionUseCasePort {

  private static final Logger log = LoggerFactory.getLogger(PromotionUseCaseImpl.class);
  private static final Set<Role> MANAGERS =
      EnumSet.of(Role.SUPER_ADMIN, Role.ADMIN, Role.TENANT_ADMIN);
  static final int MAX_ACTIVE = 100;

  private final PromotionRepositoryPort promotions;
  private final ProductRepositoryPort products;
  private final Clock clock;

  public PromotionUseCaseImpl(
      PromotionRepositoryPort promotions, ProductRepositoryPort products, Clock clock) {
    this.promotions = promotions;
    this.products = products;
    this.clock = clock;
  }

  @Override
  public List<Promotion> listPromotions(String tenantId) {
    return promotions.findByTenantId(tenantId);
  }

  @Override
  public Promotion savePromotion(
      String tenantId, String promotionId, Promotion changes, Role role) {
    if (!MANAGERS.contains(role)) {
      throw new PermissionDeniedException("Só o administrador da loja cria e altera promoções.");
    }
    Instant now = clock.instant();
    Promotion promotion;
    if (promotionId == null) {
      promotion = new Promotion();
      promotion.setId(UUID.randomUUID().toString());
      promotion.setTenantId(tenantId);
      promotion.setCreatedAt(now);
    } else {
      promotion =
          promotions
              .findById(promotionId, tenantId)
              .orElseThrow(() -> new ResourceNotFoundException("Promoção não encontrada."));
    }
    promotion.setName(changes.getName());
    promotion.setKind(changes.getKind());
    promotion.setProductIds(changes.getProductIds());
    promotion.setPrice(changes.getKind() == PromotionKind.FIXED_PRICE ? changes.getPrice() : 0);
    promotion.setPercent(changes.getKind() == PromotionKind.PERCENT_OFF ? changes.getPercent() : 0);
    boolean buyAndPay = changes.getKind() == PromotionKind.BUY_X_PAY_Y;
    promotion.setBuyQuantity(buyAndPay ? changes.getBuyQuantity() : 0);
    promotion.setPayQuantity(buyAndPay ? changes.getPayQuantity() : 0);
    promotion.setStartsAt(changes.getStartsAt() == null ? now : changes.getStartsAt());
    promotion.setEndsAt(changes.getEndsAt());
    promotion.setWeekdays(changes.getWeekdays());
    promotion.setActive(changes.isActive());
    promotion.setUpdatedAt(now);
    promotion.validate();
    validateProducts(promotion, tenantId);
    if (promotion.isActive()) {
      ensureActiveLimit(promotion, tenantId, now);
    }
    Promotion saved = promotions.save(promotion);
    if (log.isInfoEnabled()) {
      log.info(
          "Promoção salva: tenantId={} id={} tipo={} produtos={} ativa={}",
          LogSanitizer.maskId(tenantId),
          LogSanitizer.maskId(saved.getId()),
          saved.getKind(),
          saved.getProductIds().size(),
          saved.isActive());
    }
    return saved;
  }

  private void validateProducts(Promotion promotion, String tenantId) {
    for (String productId : promotion.getProductIds()) {
      Product product =
          products
              .findById(productId)
              .filter(p -> Objects.equals(p.getTenantId(), tenantId))
              .orElseThrow(
                  () -> new BusinessException("Um dos produtos da promoção não foi encontrado."));
      if (promotion.getKind() == PromotionKind.BUY_X_PAY_Y
          && ProductUnit.orDefault(product.getUnit()).fractional()) {
        throw new BusinessException(
            "Leve e pague vale só para produto vendido por unidade: " + product.getDescription());
      }
      if (promotion.getKind() == PromotionKind.FIXED_PRICE
          && Money.compare(promotion.getPrice(), product.getPrice()) >= 0) {
        throw new BusinessException(
            "O preço promocional precisa ser menor que o preço normal de "
                + product.getDescription()
                + ".");
      }
    }
  }

  private void ensureActiveLimit(Promotion promotion, String tenantId, Instant now) {
    long others =
        promotions.findByTenantId(tenantId).stream()
            .filter(Promotion::isActive)
            .filter(p -> p.getEndsAt() == null || p.getEndsAt().isAfter(now))
            .filter(p -> !Objects.equals(p.getId(), promotion.getId()))
            .count();
    if (others >= MAX_ACTIVE) {
      throw new BusinessException(
          "A loja pode ter no máximo "
              + MAX_ACTIVE
              + " promoções ativas. Desative as que não usa mais.");
    }
  }
}
