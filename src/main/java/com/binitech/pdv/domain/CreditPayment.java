package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.PaymentMethod;
import java.time.LocalDateTime;

public record CreditPayment(
    double amount,
    PaymentMethod method,
    LocalDateTime receivedAt,
    String receivedBy,
    String receivedByName,
    String cashSessionId,
    String requestId) {}
