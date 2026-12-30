package com.binitech.pdv.adapters.outbound.asaas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.binitech.pdv.application.ports.outbound.BillingGatewayException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class AsaasGatewayNextDueDateTest {

  private HttpServer server;
  private final AtomicReference<String> method = new AtomicReference<>();
  private final AtomicReference<String> path = new AtomicReference<>();
  private final AtomicReference<String> body = new AtomicReference<>();

  private AsaasGateway gatewayAnswering(int status, String response) throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          method.set(exchange.getRequestMethod());
          path.set(exchange.getRequestURI().getPath());
          body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(status, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    server.start();
    String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v3";
    return new AsaasGateway(
        new AsaasProperties("$aact_teste", "token", baseUrl),
        RestClient.builder(),
        "America/Sao_Paulo");
  }

  @AfterEach
  void stop() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  @DisplayName("Muda a próxima cobrança da assinatura no Asaas")
  void updatesNextDueDate() throws IOException {
    AsaasGateway gateway = gatewayAnswering(200, "{\"id\":\"sub_2\"}");

    gateway.updateNextDueDate("sub_2", LocalDate.of(2028, 1, 13));

    assertEquals("POST", method.get());
    assertEquals("/v3/subscriptions/sub_2", path.get());
    assertEquals("{\"nextDueDate\":\"2028-01-13\"}", body.get());
  }

  @Test
  @DisplayName("Recusa do Asaas vira BillingGatewayException com o status")
  void refusalBecomesBillingGatewayException() throws IOException {
    AsaasGateway gateway = gatewayAnswering(400, "{\"errors\":[{\"code\":\"invalid\"}]}");
    LocalDate nextDueDate = LocalDate.of(2028, 1, 13);

    BillingGatewayException e =
        assertThrows(
            BillingGatewayException.class, () -> gateway.updateNextDueDate("sub_2", nextDueDate));

    assertTrue(e.getMessage().contains("HTTP 400"));
  }
}
