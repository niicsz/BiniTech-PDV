package com.binitech.pdv.domain;

public final class PhoneNumber {

  private static final String COUNTRY = "55";

  private PhoneNumber() {}

  public static String digits(String value) {
    if (value == null) {
      return null;
    }
    String digits = value.replaceAll("\\D", "");
    if (digits.length() >= 12 && digits.length() <= 13 && digits.startsWith(COUNTRY)) {
      digits = digits.substring(COUNTRY.length());
    }
    return digits.isEmpty() ? null : digits;
  }

  public static String format(String digits) {
    if (digits == null || digits.length() < 10 || digits.length() > 11) {
      return digits;
    }
    int split = digits.length() - 4;
    return "("
        + digits.substring(0, 2)
        + ") "
        + digits.substring(2, split)
        + "-"
        + digits.substring(split);
  }
}
