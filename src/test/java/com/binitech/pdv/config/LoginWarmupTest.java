package com.binitech.pdv.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LoginWarmupTest {

  private record Received(String method, String path, String origin, String token, String body) {}

  private final List<Received> received = new CopyOnWriteArrayList<>();
  private final AuthenticationGateway authentication = mock(AuthenticationGateway.class);
  private final StartupWarmupToken token = new StartupWarmupToken("token-da-partida");
  private HttpServer server;

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          received.add(
              new Received(
                  exchange.getRequestMethod(),
                  exchange.getRequestURI().getPath(),
                  exchange.getRequestHeaders().getFirst("Origin"),
                  exchange.getRequestHeaders().getFirst(StartupWarmupToken.HEADER),
                  new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
          exchange.sendResponseHeaders(400, -1);
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  private LoginWarmup warmup(String origin) {
    return new LoginWarmup(authentication, token, origin, HttpClient.newHttpClient());
  }

  @Test
  @DisplayName("Na partida, passa pelo preflight e por um login vazio, marcados, e aquece o Auth")
  void warmsTheLoginPathAndTheAuthClient() {
    warmup("https://www.binitechpdv.com.br").warmUp(server.getAddress().getPort());

    assertEquals(2, received.size());
    Received preflight = received.get(0);
    assertEquals("OPTIONS", preflight.method());
    assertEquals("/api/auth/login", preflight.path());
    assertEquals("https://www.binitechpdv.com.br", preflight.origin());
    assertEquals("token-da-partida", preflight.token());
    Received login = received.get(1);
    assertEquals("POST", login.method());
    assertEquals("/api/auth/login", login.path());
    assertEquals("{}", login.body());
    assertEquals("token-da-partida", login.token());
    verify(authentication).warmUp();
  }

  @Test
  @DisplayName("Sem origem liberada no CORS, pula o preflight e ainda aquece o login")
  void skipsThePreflightWithoutOrigin() {
    warmup(null).warmUp(server.getAddress().getPort());

    assertEquals(1, received.size());
    assertEquals("POST", received.get(0).method());
  }

  @Test
  @DisplayName("Servidor fora e Auth fora não derrubam a partida")
  void neverFailsTheStartup() throws IOException {
    int closedPort;
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      closedPort = socket.getLocalPort();
    }
    doThrow(new IllegalStateException("auth fora")).when(authentication).warmUp();

    warmup("https://www.binitechpdv.com.br").warmUp(closedPort);

    assertTrue(received.isEmpty());
    verify(authentication).warmUp();
  }
}
