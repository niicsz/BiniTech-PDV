package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.PosSettings;
import java.util.Optional;

public interface PosSettingsRepositoryPort {

  Optional<PosSettings> findByTenantId(String tenantId);

  PosSettings save(PosSettings settings);
}
