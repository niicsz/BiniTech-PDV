package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.CashMovementType;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.RefundMethod;
import com.binitech.pdv.utils.enums.SaleChannel;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record CashSessionSummary(
    int salesCount,
    double salesTotal,
    double discountTotal,
    double surchargeTotal,
    Map<PaymentMethod, Double> receivedByMethod,
    double cashSales,
    double cashRefunds,
    double supplies,
    double withdrawals,
    double expectedCash,
    Map<PaymentMethod, Double> creditReceived,
    Map<SaleChannel, ChannelTotal> channels) {

  public record ChannelTotal(int salesCount, double salesTotal) {}

  public CashSessionSummary {
    channels = channels == null ? Map.of() : Map.copyOf(channels);
  }

  public CashSessionSummary(
      int salesCount,
      double salesTotal,
      double discountTotal,
      double surchargeTotal,
      Map<PaymentMethod, Double> receivedByMethod,
      double cashSales,
      double cashRefunds,
      double supplies,
      double withdrawals,
      double expectedCash,
      Map<PaymentMethod, Double> creditReceived) {
    this(
        salesCount,
        salesTotal,
        discountTotal,
        surchargeTotal,
        receivedByMethod,
        cashSales,
        cashRefunds,
        supplies,
        withdrawals,
        expectedCash,
        creditReceived,
        Map.of());
  }

  public double creditReceivedCash() {
    return creditReceived.getOrDefault(PaymentMethod.CASH, 0.0);
  }

  public static CashSessionSummary of(CashSession session, List<Sale> sales) {
    int count = 0;
    BigDecimal total = BigDecimal.ZERO;
    BigDecimal discount = BigDecimal.ZERO;
    BigDecimal surcharge = BigDecimal.ZERO;
    BigDecimal refunds = BigDecimal.ZERO;
    Map<PaymentMethod, BigDecimal> byMethod = new EnumMap<>(PaymentMethod.class);
    Map<PaymentMethod, BigDecimal> credit = new EnumMap<>(PaymentMethod.class);
    Map<SaleChannel, Integer> channelCount = new EnumMap<>(SaleChannel.class);
    Map<SaleChannel, BigDecimal> channelTotal = new EnumMap<>(SaleChannel.class);
    for (Sale sale : sales) {
      if (Objects.equals(sale.getCashSessionId(), session.getId())) {
        count++;
        total = total.add(Money.of(sale.getTotalAmount()));
        discount = discount.add(Money.of(sale.getDiscount()));
        surcharge = surcharge.add(Money.of(sale.getSurcharge()));
        addPayments(sale, byMethod);
        channelCount.merge(sale.channelOrCounter(), 1, Integer::sum);
        channelTotal.merge(
            sale.channelOrCounter(), Money.of(sale.getTotalAmount()), BigDecimal::add);
      }
      for (CreditPayment received : sale.creditReceipts()) {
        if (received.method() != null
            && Objects.equals(received.cashSessionId(), session.getId())) {
          credit.merge(received.method(), Money.of(received.amount()), BigDecimal::add);
        }
      }
      for (SaleReturn saleReturn : sale.getReturns()) {
        if (Objects.equals(saleReturn.getCashSessionId(), session.getId())
            && saleReturn.getRefundMethod() == RefundMethod.CASH) {
          refunds = refunds.add(Money.of(saleReturn.getRefundAmount()));
        }
      }
    }
    BigDecimal cash = byMethod.getOrDefault(PaymentMethod.CASH, BigDecimal.ZERO);
    BigDecimal supplies = movements(session, CashMovementType.SUPPLY);
    BigDecimal withdrawals = movements(session, CashMovementType.WITHDRAWAL);
    BigDecimal expected =
        Money.of(session.getOpeningAmount())
            .add(cash)
            .add(credit.getOrDefault(PaymentMethod.CASH, BigDecimal.ZERO))
            .add(supplies)
            .subtract(withdrawals)
            .subtract(refunds);
    return new CashSessionSummary(
        count,
        total.doubleValue(),
        discount.doubleValue(),
        surcharge.doubleValue(),
        amounts(byMethod),
        cash.doubleValue(),
        refunds.doubleValue(),
        supplies.doubleValue(),
        withdrawals.doubleValue(),
        expected.doubleValue(),
        amounts(credit),
        channels(channelCount, channelTotal));
  }

  private static Map<SaleChannel, ChannelTotal> channels(
      Map<SaleChannel, Integer> count, Map<SaleChannel, BigDecimal> total) {
    Map<SaleChannel, ChannelTotal> channels = new EnumMap<>(SaleChannel.class);
    count.forEach(
        (channel, sales) ->
            channels.put(
                channel,
                new ChannelTotal(
                    sales, total.getOrDefault(channel, BigDecimal.ZERO).doubleValue())));
    return channels;
  }

  private static Map<PaymentMethod, Double> amounts(Map<PaymentMethod, BigDecimal> totals) {
    Map<PaymentMethod, Double> amounts = new EnumMap<>(PaymentMethod.class);
    totals.forEach((method, amount) -> amounts.put(method, amount.doubleValue()));
    return amounts;
  }

  private static void addPayments(Sale sale, Map<PaymentMethod, BigDecimal> byMethod) {
    for (Payment payment : sale.getPayments()) {
      if (payment.getMethod() != null) {
        byMethod.merge(payment.getMethod(), Money.of(payment.getAmount()), BigDecimal::add);
      }
    }
    BigDecimal change = Money.of(sale.getChange());
    if (change.signum() > 0) {
      byMethod.merge(PaymentMethod.CASH, change.negate(), BigDecimal::add);
    }
  }

  private static BigDecimal movements(CashSession session, CashMovementType type) {
    return session.getMovements().stream()
        .filter(m -> m.type() == type)
        .map(m -> Money.of(m.amount()))
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }
}
