package com.binitech.pdv.application.ports.outbound;

import com.binitech.pdv.domain.ScaleSettings;
import java.util.Optional;

public interface ScaleSettingsRepositoryPort {

  Optional<ScaleSettings> findByTenantId(String tenantId);

  ScaleSettings save(ScaleSettings settings);
}
