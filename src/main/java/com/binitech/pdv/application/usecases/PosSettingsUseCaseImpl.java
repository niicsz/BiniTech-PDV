package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.PosSettingsUseCasePort;
import com.binitech.pdv.application.ports.outbound.PosSettingsRepositoryPort;
import com.binitech.pdv.domain.PosSettings;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.Role;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PosSettingsUseCaseImpl implements PosSettingsUseCasePort {

  private static final Logger log = LoggerFactory.getLogger(PosSettingsUseCaseImpl.class);

  private final PosSettingsRepositoryPort repository;
  private final Clock clock;

  public PosSettingsUseCaseImpl(PosSettingsRepositoryPort repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  @Override
  public PosSettings settings(String tenantId) {
    return repository.findByTenantId(tenantId).orElseGet(() -> PosSettings.defaults(tenantId));
  }

  @Override
  public PosSettings update(String tenantId, Role role, PosSettingsChange change) {
    if (role == null || !role.managesStore()) {
      throw new PermissionDeniedException(
          "Só o administrador da loja muda as preferências do caixa.");
    }
    PosSettings saved =
        repository.save(
            new PosSettings(
                    tenantId,
                    change.receiptPrint(),
                    change.methods(),
                    change.serviceFeePercent(),
                    clock.instant())
                .validated());
    if (log.isInfoEnabled()) {
      log.info(
          "Preferências do caixa salvas: tenantId={} comprovante={} formas={} taxa={}",
          LogSanitizer.maskId(tenantId),
          saved.receiptPrint(),
          saved.paymentMethods(),
          saved.serviceFeePercent());
    }
    return saved;
  }
}
