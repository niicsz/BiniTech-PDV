package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;

public record ManagerPin(String userId, String tenantId, String hash, Instant updatedAt) {

  public static final int MAX_FAILURES = 5;
  public static final Duration LOCK = Duration.ofMinutes(15);
  private static final Pattern FORMAT = Pattern.compile("[0-9]{6}");
  private static final String ASCENDING = "01234567890";
  private static final String DESCENDING = "09876543210";

  public static void requireValid(String pin) {
    if (pin == null || !FORMAT.matcher(pin).matches()) {
      throw new BusinessException("O PIN precisa ter 6 números.");
    }
    if (pin.chars().distinct().count() < 3 || ASCENDING.contains(pin) || DESCENDING.contains(pin)) {
      throw new BusinessException(
          "Escolha um PIN mais difícil: sem sequência como 123456 e com pelo menos 3 números diferentes.");
    }
  }
}
