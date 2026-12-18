package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.PosSettings;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ReceiptPrint;
import com.binitech.pdv.utils.enums.Role;
import java.util.List;

public interface PosSettingsUseCasePort {

  PosSettings settings(String tenantId);

  PosSettings update(String tenantId, Role role, PosSettingsChange change);

  record PosSettingsChange(
      ReceiptPrint receiptPrint, List<PaymentMethod> methods, double serviceFeePercent) {}
}
