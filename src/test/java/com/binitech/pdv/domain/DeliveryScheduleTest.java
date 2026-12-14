package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.pdv.domain.exception.BusinessException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DeliveryScheduleTest {

  private static final Instant MONDAY_NOON = Instant.parse("2026-12-14T15:00:00Z");

  private static DeliverySchedule schedule(
      int minHours, int maxDays, String opensAt, String closesAt, Set<DayOfWeek> days) {
    return new DeliverySchedule(
        true, minHours, maxDays, LocalTime.parse(opensAt), LocalTime.parse(closesAt), days);
  }

  private static DeliverySchedule bakery() {
    return schedule(24, 30, "08:00", "18:00", EnumSet.complementOf(EnumSet.of(DayOfWeek.SUNDAY)));
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "2026-12-15T15:00:00Z",
    "2026-12-16T11:00:00Z",
    "2026-12-19T21:00:00Z",
    "2027-01-13T21:00:00Z"
  })
  @DisplayName("Aceita do primeiro ao último horário permitido, na hora de Brasília")
  void acceptsValidTimes(String when) {
    DeliverySchedule schedule = bakery();
    Instant requested = Instant.parse(when);

    assertThatCode(() -> schedule.ensureAccepts(requested, MONDAY_NOON)).doesNotThrowAnyException();
  }

  @ParameterizedTest(name = "{0}: {1}")
  @CsvSource({
    "2026-12-15T14:59:00Z, 24 horas",
    "2026-12-13T15:00:00Z, 24 horas",
    "2026-12-16T10:59:00Z, entre 08:00 e 18:00",
    "2026-12-16T21:01:00Z, entre 08:00 e 18:00",
    "2026-12-20T15:00:00Z, dia da semana",
    "2027-01-14T03:00:00Z, 30 dias",
    "-1000000000-01-01T00:00:00Z, 24 horas",
    "+1000000000-12-31T23:59:59Z, 30 dias"
  })
  @DisplayName("Recusa horário fora da antecedência, do expediente, do dia ou do limite")
  void refusesInvalidTimes(String when, String message) {
    DeliverySchedule schedule = bakery();
    Instant requested = Instant.parse(when);

    assertThatThrownBy(() -> schedule.ensureAccepts(requested, MONDAY_NOON))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining(message);
  }

  @Test
  @DisplayName("Loja com encomendas desligadas recusa qualquer data")
  void disabledRefuses() {
    DeliverySchedule schedule = DeliverySchedule.disabled();
    Instant requested = Instant.parse("2026-12-16T15:00:00Z");

    assertThatThrownBy(() -> schedule.ensureAccepts(requested, MONDAY_NOON))
        .hasMessageContaining("não aceita encomendas");
    assertThatCode(schedule::validate).doesNotThrowAnyException();
  }

  @Test
  @DisplayName("Configuração inválida é recusada com a explicação do problema")
  void validatesSettings() {
    Set<DayOfWeek> days = EnumSet.of(DayOfWeek.FRIDAY);

    assertInvalid(schedule(0, 30, "08:00", "18:00", days), "antecedência mínima");
    assertInvalid(schedule(721, 90, "08:00", "18:00", days), "antecedência mínima");
    assertInvalid(schedule(24, 0, "08:00", "18:00", days), "dias à frente");
    assertInvalid(schedule(24, 91, "08:00", "18:00", days), "dias à frente");
    assertInvalid(schedule(49, 2, "08:00", "18:00", days), "não pode passar do limite");
    assertInvalid(schedule(24, 30, "18:00", "18:00", days), "horário final");
    assertInvalid(
        schedule(24, 30, "08:00", "18:00", EnumSet.noneOf(DayOfWeek.class)), "dia da semana");
  }

  @Test
  @DisplayName("A data aparece por extenso, na hora de Brasília")
  void formatsInPortuguese() {
    assertThat(DeliverySchedule.format(Instant.parse("2026-12-20T00:30:00Z")))
        .isEqualTo("sábado, 19/12, às 21:30");
  }

  private static void assertInvalid(DeliverySchedule schedule, String message) {
    assertThatThrownBy(schedule::validate)
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining(message);
  }
}
