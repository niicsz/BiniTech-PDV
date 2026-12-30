package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.BillingGatewayPort;
import com.binitech.pdv.application.ports.outbound.CheckoutSessionRepositoryPort;

public record BillingCheckoutSettings(
    String frontendUrl,
    BillingGatewayPort billingGateway,
    CheckoutSessionRepositoryPort checkoutSessionRepository) {}
