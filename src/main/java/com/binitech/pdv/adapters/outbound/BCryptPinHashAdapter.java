package com.binitech.pdv.adapters.outbound;

import com.binitech.pdv.application.ports.outbound.PinHashPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class BCryptPinHashAdapter implements PinHashPort {

  private static final int STRENGTH = 12;

  private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(STRENGTH);

  @Override
  public String encode(String pin) {
    return encoder.encode(pin);
  }

  @Override
  public boolean matches(String pin, String hash) {
    return encoder.matches(pin, hash);
  }
}
