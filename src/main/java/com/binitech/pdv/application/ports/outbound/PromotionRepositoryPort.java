package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.Promotion;
import java.util.List;
import java.util.Optional;

public interface PromotionRepositoryPort {

  List<Promotion> findByTenantId(String tenantId);

  Optional<Promotion> findById(String id, String tenantId);

  Promotion save(Promotion promotion);
}
