package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.pdv.application.ports.outbound.NewsSeenRepositoryPort;
import com.binitech.pdv.domain.exception.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NewsUseCaseImplTest {

  private final Map<String, LocalDate> store = new HashMap<>();
  private final NewsSeenRepositoryPort repository =
      new NewsSeenRepositoryPort() {
        @Override
        public Optional<LocalDate> seenUpTo(String userId, String tenantId) {
          return Optional.ofNullable(store.get(tenantId + "/" + userId));
        }

        @Override
        public void markSeen(String userId, String tenantId, LocalDate seenUpTo) {
          store.merge(tenantId + "/" + userId, seenUpTo, (a, b) -> a.isAfter(b) ? a : b);
        }
      };
  private final NewsUseCaseImpl useCase =
      new NewsUseCaseImpl(
          repository, Clock.fixed(Instant.parse("2026-12-18T02:00:00Z"), ZoneOffset.UTC));

  @Test
  @DisplayName("Quem nunca abriu as novidades não tem dia; depois guarda o mais recente")
  void remembersTheNewestDay() {
    assertThat(useCase.seenUpTo("u1", "t1")).isEmpty();
    assertThat(useCase.markSeen("u1", "t1", LocalDate.of(2026, 12, 17)))
        .isEqualTo(LocalDate.of(2026, 12, 17));
    assertThat(useCase.markSeen("u1", "t1", LocalDate.of(2026, 12, 10)))
        .isEqualTo(LocalDate.of(2026, 12, 17));
    assertThat(useCase.seenUpTo("u2", "t1")).isEmpty();
  }

  @Test
  @DisplayName("Recusa data vazia e data depois de amanhã, no horário de Brasília")
  void refusesInvalidDays() {
    LocalDate dayAfterTomorrow = LocalDate.of(2026, 12, 19);
    assertThatThrownBy(() -> useCase.markSeen("u1", "t1", null))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> useCase.markSeen("u1", "t1", dayAfterTomorrow))
        .isInstanceOf(BusinessException.class);
    assertThat(useCase.markSeen("u1", "t1", LocalDate.of(2026, 12, 18)))
        .isEqualTo(LocalDate.of(2026, 12, 18));
  }
}
