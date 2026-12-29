package com.binitech.pdv.application.ports.outbound;

import java.time.LocalDate;
import java.util.Optional;

public interface NewsSeenRepositoryPort {

  Optional<LocalDate> seenUpTo(String userId, String tenantId);

  void markSeen(String userId, String tenantId, LocalDate seenUpTo);
}
