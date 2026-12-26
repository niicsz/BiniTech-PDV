package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.NewsUseCasePort;
import com.binitech.pdv.application.ports.outbound.NewsSeenRepositoryPort;
import com.binitech.pdv.domain.exception.BusinessException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

public class NewsUseCaseImpl implements NewsUseCasePort {

  private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");

  private final NewsSeenRepositoryPort repository;
  private final Clock clock;

  public NewsUseCaseImpl(NewsSeenRepositoryPort repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  @Override
  public Optional<LocalDate> seenUpTo(String userId, String tenantId) {
    return repository.seenUpTo(userId, tenantId);
  }

  @Override
  public LocalDate markSeen(String userId, String tenantId, LocalDate seenUpTo) {
    if (seenUpTo == null) {
      throw new BusinessException("Informe até que dia as novidades foram vistas.");
    }
    if (seenUpTo.isAfter(LocalDate.now(clock.withZone(BRASILIA)).plusDays(1))) {
      throw new BusinessException("Data das novidades no futuro.");
    }
    repository.markSeen(userId, tenantId, seenUpTo);
    return repository.seenUpTo(userId, tenantId).orElse(seenUpTo);
  }
}
