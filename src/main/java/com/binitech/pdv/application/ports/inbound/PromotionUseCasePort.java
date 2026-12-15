package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.utils.enums.Role;
import java.util.List;

public interface PromotionUseCasePort {

  List<Promotion> listPromotions(String tenantId);

  Promotion savePromotion(String tenantId, String promotionId, Promotion changes, Role role);
}
