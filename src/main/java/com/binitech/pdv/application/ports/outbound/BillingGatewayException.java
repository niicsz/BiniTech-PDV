package com.binitech.pdv.application.ports.outbound;

public class BillingGatewayException extends RuntimeException {

  public BillingGatewayException(String message, Throwable cause) {
    super(message, cause);
  }
}
