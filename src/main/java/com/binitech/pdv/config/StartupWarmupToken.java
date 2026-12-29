package com.binitech.pdv.config;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Objects;

public final class StartupWarmupToken {

  public static final String HEADER = "X-Startup-Warmup";

  private static final int TOKEN_BYTES = 32;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final String value;

  public StartupWarmupToken() {
    this(randomValue());
  }

  StartupWarmupToken(String value) {
    this.value = Objects.requireNonNull(value);
  }

  private static String randomValue() {
    byte[] bytes = new byte[TOKEN_BYTES];
    RANDOM.nextBytes(bytes);
    return HexFormat.of().formatHex(bytes);
  }

  public String value() {
    return value;
  }

  public boolean matches(HttpServletRequest request) {
    String header = request.getHeader(HEADER);
    return header != null
        && MessageDigest.isEqual(
            header.getBytes(StandardCharsets.UTF_8), value.getBytes(StandardCharsets.UTF_8));
  }
}
