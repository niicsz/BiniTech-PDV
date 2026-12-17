package com.binitech.pdv.adapters.outbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.binitech.pdv.domain.CashClosingEmail;
import com.binitech.pdv.domain.EmailEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CashClosingEmailHtmlTest {

  private static String sentBody(CashClosingEmail closing) {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    AtomicReference<String> body = new AtomicReference<>();
    server
        .expect(requestTo("https://api.resend.com/emails"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(request -> body.set(((MockClientHttpRequest) request).getBodyAsString()))
        .andRespond(withSuccess());
    new ResendEmailServiceAdapter(builder, "chave", "loja@binitechpdv.com.br", "https://app.test")
        .send(EmailEvent.cashClosing("dono@loja.com.br", "Mercadinho <Bom> Preço", closing));
    server.verify();
    return body.get();
  }

  private static CashClosingEmail closing(Double counted, Double difference, String notes) {
    Map<String, Double> byMethod = new LinkedHashMap<>();
    byMethod.put("CASH", 30.0);
    byMethod.put("PIX", 1250.5);
    return new CashClosingEmail(
        "Maria",
        "11/12/2026 08:00",
        "11/12/2026 18:00",
        12,
        1280.5,
        byMethod,
        100.0,
        0,
        20.0,
        0,
        35.0,
        110.0,
        counted,
        difference,
        notes);
  }

  @Test
  @DisplayName("E-mail do fechamento traz assunto, valores em reais e a falta destacada")
  void rendersShortage() {
    String body = sentBody(closing(100.0, -10.0, "faltou <troco>"));

    assertThat(body).contains("Fiado recebido em dinheiro");
    assertThat(body)
        .contains("Fechamento de caixa — Maria — 11/12/2026 18:00")
        .contains("Mercadinho &lt;Bom&gt; Preço")
        .contains("R$ 1.280,50")
        .contains("Pix")
        .contains("Esperado")
        .contains("R$ 110,00")
        .contains("Falta R$ 10,00 no caixa.")
        .contains("faltou &lt;troco&gt;")
        .contains("https://app.test/cash-sessions")
        .doesNotContain("<troco>");
  }

  @Test
  @DisplayName("Sem contagem, o e-mail avisa que o caixa fechou sem conferência")
  void rendersWithoutCount() {
    assertThat(sentBody(closing(null, null, null)))
        .contains("Caixa fechado sem conferência do dinheiro.")
        .doesNotContain("Observação");
  }

  @Test
  @DisplayName("Contagem igual ao esperado aparece como caixa conferido")
  void rendersBalanced() {
    assertThat(sentBody(closing(110.0, 0.0, null))).contains("Caixa conferido: sem diferença.");
  }
}
