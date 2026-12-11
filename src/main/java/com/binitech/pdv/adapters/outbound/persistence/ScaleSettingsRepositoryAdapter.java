package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.ScaleSettingsDocument;
import com.binitech.pdv.application.ports.outbound.ScaleSettingsRepositoryPort;
import com.binitech.pdv.domain.ScaleSettings;
import com.binitech.pdv.utils.enums.ScaleLabelValue;
import java.util.Optional;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

@Component
public class ScaleSettingsRepositoryAdapter implements ScaleSettingsRepositoryPort {

  private final MongoTemplate mongo;

  public ScaleSettingsRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public Optional<ScaleSettings> findByTenantId(String tenantId) {
    return Optional.ofNullable(mongo.findById(tenantId, ScaleSettingsDocument.class))
        .map(ScaleSettingsRepositoryAdapter::toDomain);
  }

  @Override
  public ScaleSettings save(ScaleSettings settings) {
    ScaleSettingsDocument document =
        ScaleSettingsDocument.builder()
            .tenantId(settings.tenantId())
            .enabled(settings.enabled())
            .codeLength(settings.codeLength())
            .valueType(settings.valueType().name())
            .updatedAt(settings.updatedAt())
            .build();
    return toDomain(mongo.save(document));
  }

  private static ScaleSettings toDomain(ScaleSettingsDocument document) {
    ScaleLabelValue valueType;
    try {
      valueType = ScaleLabelValue.valueOf(document.getValueType());
    } catch (IllegalArgumentException | NullPointerException e) {
      valueType = ScaleLabelValue.PRICE;
    }
    int codeLength =
        document.getCodeLength() < ScaleSettings.MIN_CODE_LENGTH
                || document.getCodeLength() > ScaleSettings.MAX_CODE_LENGTH
            ? ScaleSettings.DEFAULT_CODE_LENGTH
            : document.getCodeLength();
    return new ScaleSettings(
        document.getTenantId(),
        document.isEnabled(),
        codeLength,
        valueType,
        document.getUpdatedAt());
  }
}
