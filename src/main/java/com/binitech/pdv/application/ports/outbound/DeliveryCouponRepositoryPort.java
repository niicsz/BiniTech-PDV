package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.DeliveryCoupon;
import java.util.List;
import java.util.Optional;

public interface DeliveryCouponRepositoryPort {

  List<DeliveryCoupon> findByTenantId(String tenantId);

  Optional<DeliveryCoupon> findById(String id, String tenantId);

  Optional<DeliveryCoupon> findByCode(String tenantId, String code);

  DeliveryCoupon save(DeliveryCoupon coupon);

  boolean registerUse(String id, String tenantId);

  void releaseUse(String id, String tenantId);
}
