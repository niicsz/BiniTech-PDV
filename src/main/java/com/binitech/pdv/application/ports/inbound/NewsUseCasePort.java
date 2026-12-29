package com.binitech.pdv.application.ports.inbound;

import java.time.LocalDate;
import java.util.Optional;

public interface NewsUseCasePort {

  Optional<LocalDate> seenUpTo(String userId, String tenantId);

  LocalDate markSeen(String userId, String tenantId, LocalDate seenUpTo);
}
