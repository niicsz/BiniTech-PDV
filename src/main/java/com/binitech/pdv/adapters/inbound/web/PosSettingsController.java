package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.PosSettingsApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.PaymentMethodEnum;
import com.binitech.pdv.adapters.inbound.web.generated.model.PosSettingsDTO;
import com.binitech.pdv.application.ports.inbound.PosSettingsUseCasePort;
import com.binitech.pdv.application.ports.inbound.PosSettingsUseCasePort.PosSettingsChange;
import com.binitech.pdv.domain.PosSettings;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.ReceiptPrint;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PosSettingsController implements PosSettingsApi {

  private final PosSettingsUseCasePort settings;
  private final AuthenticatedUserProvider userProvider;

  public PosSettingsController(
      PosSettingsUseCasePort settings, AuthenticatedUserProvider userProvider) {
    this.settings = settings;
    this.userProvider = userProvider;
  }

  @Override
  public ResponseEntity<PosSettingsDTO> getPosSettings() {
    return ResponseEntity.ok(toDto(settings.settings(userProvider.getTenantId())));
  }

  @Override
  public ResponseEntity<PosSettingsDTO> updatePosSettings(PosSettingsDTO dto) {
    if (dto.getReceiptPrint() == null) {
      throw new BusinessException("Escolha se o caixa pergunta, sempre imprime ou nunca imprime.");
    }
    List<PaymentMethod> methods =
        dto.getPaymentMethods() == null
            ? List.of()
            : dto.getPaymentMethods().stream()
                .map(method -> PaymentMethod.valueOf(method.getValue()))
                .toList();
    PosSettings saved =
        settings.update(
            userProvider.getTenantId(),
            userProvider.getUserRole(),
            new PosSettingsChange(
                ReceiptPrint.valueOf(dto.getReceiptPrint().getValue()),
                methods,
                dto.getServiceFeePercent() == null ? 0 : dto.getServiceFeePercent()));
    return ResponseEntity.ok(toDto(saved));
  }

  private static PosSettingsDTO toDto(PosSettings settings) {
    return new PosSettingsDTO()
        .receiptPrint(PosSettingsDTO.ReceiptPrintEnum.fromValue(settings.receiptPrint().name()))
        .paymentMethods(
            settings.paymentMethods().stream()
                .map(method -> PaymentMethodEnum.fromValue(method.name()))
                .toList())
        .serviceFeePercent(settings.serviceFeePercent());
  }
}
