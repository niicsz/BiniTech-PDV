package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

public record DeliverySchedule(
    boolean enabled,
    int minHours,
    int maxDays,
    LocalTime opensAt,
    LocalTime closesAt,
    Set<DayOfWeek> days) {

  public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
  public static final int MAX_MIN_HOURS = 720;
  public static final int MAX_MAX_DAYS = 90;

  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofPattern("EEEE, dd/MM, 'às' HH:mm", Locale.of("pt", "BR"));

  public static DeliverySchedule disabled() {
    return new DeliverySchedule(
        false,
        24,
        30,
        LocalTime.of(8, 0),
        LocalTime.of(18, 0),
        EnumSet.complementOf(EnumSet.of(DayOfWeek.SUNDAY)));
  }

  public void validate() {
    if (minHours < 1 || minHours > MAX_MIN_HOURS) {
      throw new BusinessException(
          "A antecedência mínima da encomenda vai de 1 a " + MAX_MIN_HOURS + " horas.");
    }
    if (maxDays < 1 || maxDays > MAX_MAX_DAYS) {
      throw new BusinessException(
          "A encomenda pode ser marcada para até " + MAX_MAX_DAYS + " dias à frente.");
    }
    if (minHours > maxDays * 24) {
      throw new BusinessException(
          "A antecedência mínima não pode passar do limite de dias da encomenda.");
    }
    if (opensAt == null || closesAt == null || !opensAt.isBefore(closesAt)) {
      throw new BusinessException("O horário final da encomenda precisa ser depois do inicial.");
    }
    if (days == null || days.isEmpty()) {
      throw new BusinessException("Escolha ao menos um dia da semana para as encomendas.");
    }
  }

  public void ensureAccepts(Instant requested, Instant now) {
    if (!enabled) {
      throw new BusinessException("Esta loja não aceita encomendas com data marcada.");
    }
    if (requested.isBefore(now.plus(minHours, ChronoUnit.HOURS))) {
      throw new BusinessException(
          "A encomenda precisa de pelo menos "
              + (minHours == 1 ? "1 hora" : minHours + " horas")
              + " de antecedência.");
    }
    LocalDate lastDay = LocalDate.ofInstant(now, ZONE).plusDays(maxDays);
    if (!requested.isBefore(lastDay.plusDays(1).atStartOfDay(ZONE).toInstant())) {
      throw new BusinessException(
          "A loja aceita encomendas para até "
              + (maxDays == 1 ? "1 dia" : maxDays + " dias")
              + " à frente.");
    }
    LocalDateTime when = LocalDateTime.ofInstant(requested, ZONE);
    if (!days.contains(when.getDayOfWeek())) {
      throw new BusinessException("A loja não atende encomendas nesse dia da semana.");
    }
    LocalTime time = when.toLocalTime();
    if (time.isBefore(opensAt) || time.isAfter(closesAt)) {
      throw new BusinessException("Escolha um horário entre " + opensAt + " e " + closesAt + ".");
    }
  }

  public static String format(Instant when) {
    return WHEN.format(when.atZone(ZONE));
  }
}
