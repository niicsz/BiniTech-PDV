package com.binitech.pdv.domain;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

public record CashClosingEmail(
    String operatorName,
    String openedAt,
    String closedAt,
    int salesCount,
    double salesTotal,
    Map<String, Double> receivedByMethod,
    double openingAmount,
    double supplies,
    double withdrawals,
    double cashRefunds,
    double creditReceivedCash,
    double expectedCash,
    Double countedAmount,
    Double difference,
    String notes) {

  private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

  public static CashClosingEmail of(
      CashSession session, CashSessionSummary summary, ZoneId businessZone) {
    Map<String, Double> byMethod = new LinkedHashMap<>();
    summary.receivedByMethod().forEach((method, amount) -> byMethod.put(method.name(), amount));
    return new CashClosingEmail(
        session.getOperatorName(),
        format(session.getOpenedAt(), businessZone),
        format(session.getClosedAt(), businessZone),
        summary.salesCount(),
        summary.salesTotal(),
        byMethod,
        session.getOpeningAmount(),
        summary.supplies(),
        summary.withdrawals(),
        summary.cashRefunds(),
        summary.creditReceivedCash(),
        summary.expectedCash(),
        session.getCountedAmount(),
        session.getDifference(),
        session.getNotes());
  }

  private static String format(LocalDateTime value, ZoneId businessZone) {
    if (value == null) {
      return "";
    }
    return value.atZone(ZoneId.systemDefault()).withZoneSameInstant(businessZone).format(FORMAT);
  }
}
