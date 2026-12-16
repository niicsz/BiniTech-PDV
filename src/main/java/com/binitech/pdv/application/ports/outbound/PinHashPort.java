package com.binitech.pdv.application.ports.outbound;

public interface PinHashPort {

  String encode(String pin);

  boolean matches(String pin, String hash);
}
