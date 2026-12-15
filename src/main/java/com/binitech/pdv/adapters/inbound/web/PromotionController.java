package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.PromotionsApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.PromotionDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SavePromotionDTO;
import com.binitech.pdv.application.ports.inbound.PromotionUseCasePort;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PromotionController implements PromotionsApi {

  private final PromotionUseCasePort promotions;
  private final AuthenticatedUserProvider userProvider;

  public PromotionController(
      PromotionUseCasePort promotions, AuthenticatedUserProvider userProvider) {
    this.promotions = promotions;
    this.userProvider = userProvider;
  }

  @Override
  public ResponseEntity<List<PromotionDTO>> listPromotions() {
    return ResponseEntity.ok(
        promotions.listPromotions(userProvider.getTenantId()).stream()
            .map(PromotionWebMapper::toDto)
            .toList());
  }

  @Override
  public ResponseEntity<PromotionDTO> createPromotion(SavePromotionDTO dto) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            PromotionWebMapper.toDto(
                promotions.savePromotion(
                    userProvider.getTenantId(),
                    null,
                    PromotionWebMapper.toDomain(dto),
                    userProvider.getUserRole())));
  }

  @Override
  public ResponseEntity<PromotionDTO> updatePromotion(String id, SavePromotionDTO dto) {
    return ResponseEntity.ok(
        PromotionWebMapper.toDto(
            promotions.savePromotion(
                userProvider.getTenantId(),
                id,
                PromotionWebMapper.toDomain(dto),
                userProvider.getUserRole())));
  }
}
