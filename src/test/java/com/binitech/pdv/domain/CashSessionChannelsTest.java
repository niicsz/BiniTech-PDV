package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.SaleChannel;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CashSessionChannelsTest {

  private static Sale sale(String session, SaleChannel channel, double total) {
    Sale sale = new Sale();
    sale.setCashSessionId(session);
    sale.setChannel(channel);
    sale.setTotalAmount(total);
    sale.setPayments(List.of(new Payment(PaymentMethod.PIX, total)));
    return sale;
  }

  @Test
  @DisplayName("Separa balcão e delivery no turno, e venda sem canal conta como balcão")
  void splitsSalesByChannel() {
    CashSession session = new CashSession();
    session.setId("cx1");

    CashSessionSummary summary =
        CashSessionSummary.of(
            session,
            List.of(
                sale("cx1", null, 10.10),
                sale("cx1", SaleChannel.COUNTER, 5),
                sale("cx1", SaleChannel.DELIVERY, 32.5),
                sale("cx2", SaleChannel.DELIVERY, 99)));

    assertThat(summary.channels())
        .containsEntry(SaleChannel.COUNTER, new CashSessionSummary.ChannelTotal(2, 15.10))
        .containsEntry(SaleChannel.DELIVERY, new CashSessionSummary.ChannelTotal(1, 32.5))
        .hasSize(2);
    assertThat(summary.salesTotal()).isEqualTo(47.60);
  }

  @Test
  @DisplayName("Turno sem venda não tem canal, e o resumo antigo sem canal continua válido")
  void emptyChannels() {
    CashSession session = new CashSession();
    session.setId("cx1");
    assertThat(CashSessionSummary.of(session, List.of()).channels()).isEmpty();
    assertThat(
            new CashSessionSummary(
                    0, 0, 0, 0, java.util.Map.of(), 0, 0, 0, 0, 0, java.util.Map.of())
                .channels())
        .isEmpty();
  }
}
