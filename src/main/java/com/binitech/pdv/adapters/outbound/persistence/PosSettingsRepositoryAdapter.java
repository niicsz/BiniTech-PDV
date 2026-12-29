package com.binitech.pdv.adapters.outbound.persistence;

import com.binitech.pdv.adapters.outbound.persistence.document.PosSettingsDocument;
import com.binitech.pdv.application.ports.outbound.PosSettingsRepositoryPort;
import com.binitech.pdv.domain.PosSettings;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ReceiptPrint;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

@Component
public class PosSettingsRepositoryAdapter implements PosSettingsRepositoryPort {

  private final MongoTemplate mongo;

  public PosSettingsRepositoryAdapter(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  @Override
  public Optional<PosSettings> findByTenantId(String tenantId) {
    return Optional.ofNullable(mongo.findById(tenantId, PosSettingsDocument.class))
        .map(PosSettingsRepositoryAdapter::toDomain);
  }

  @Override
  public PosSettings save(PosSettings settings) {
    PosSettingsDocument document =
        PosSettingsDocument.builder()
            .tenantId(settings.tenantId())
            .receiptPrint(settings.receiptPrint().name())
            .paymentMethods(settings.paymentMethods().stream().map(Enum::name).toList())
            .serviceFeePercent(settings.serviceFeePercent())
            .updatedAt(settings.updatedAt())
            .build();
    return toDomain(mongo.save(document));
  }

  private static PosSettings toDomain(PosSettingsDocument document) {
    ReceiptPrint receiptPrint =
        Arrays.stream(ReceiptPrint.values())
            .filter(value -> value.name().equals(document.getReceiptPrint()))
            .findFirst()
            .orElse(ReceiptPrint.ASK);
    List<PaymentMethod> methods =
        document.getPaymentMethods() == null
            ? List.of()
            : document.getPaymentMethods().stream()
                .map(PosSettingsRepositoryAdapter::method)
                .filter(Objects::nonNull)
                .filter(PosSettings.DEFAULT_METHODS::contains)
                .distinct()
                .toList();
    return new PosSettings(
        document.getTenantId(),
        receiptPrint,
        methods.isEmpty() ? PosSettings.DEFAULT_METHODS : methods,
        serviceFee(document.getServiceFeePercent()),
        document.getUpdatedAt());
  }

  private static double serviceFee(Double percent) {
    return percent == null
            || !Double.isFinite(percent)
            || percent < 0
            || percent > PosSettings.MAX_SERVICE_FEE_PERCENT
        ? 0
        : percent;
  }

  private static PaymentMethod method(String name) {
    return Arrays.stream(PaymentMethod.values())
        .filter(value -> value.name().equals(name))
        .findFirst()
        .orElse(null);
  }
}
