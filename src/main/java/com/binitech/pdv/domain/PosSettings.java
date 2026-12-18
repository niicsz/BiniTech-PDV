package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ReceiptPrint;
import java.time.Instant;
import java.util.List;

public record PosSettings(
    String tenantId,
    ReceiptPrint receiptPrint,
    List<PaymentMethod> paymentMethods,
    Instant updatedAt) {

  public static final List<PaymentMethod> DEFAULT_METHODS =
      List.of(
          PaymentMethod.CASH,
          PaymentMethod.CREDIT_CARD,
          PaymentMethod.DEBIT_CARD,
          PaymentMethod.PIX,
          PaymentMethod.CREDIARIO);

  public PosSettings {
    paymentMethods = paymentMethods == null ? List.of() : List.copyOf(paymentMethods);
  }

  public static PosSettings defaults(String tenantId) {
    return new PosSettings(tenantId, ReceiptPrint.ASK, DEFAULT_METHODS, null);
  }

  public PosSettings validated() {
    if (receiptPrint == null) {
      throw new BusinessException("Escolha se o caixa pergunta, sempre imprime ou nunca imprime.");
    }
    if (paymentMethods.isEmpty()) {
      throw new BusinessException("Deixe pelo menos uma forma de pagamento ligada.");
    }
    if (paymentMethods.stream().distinct().count() != paymentMethods.size()) {
      throw new BusinessException("Cada forma de pagamento aparece uma vez só.");
    }
    if (!DEFAULT_METHODS.containsAll(paymentMethods)) {
      throw new BusinessException("Forma de pagamento que o caixa não usa.");
    }
    return this;
  }
}
