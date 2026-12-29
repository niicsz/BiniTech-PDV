package com.binitech.pdv.config;

import com.binitech.pdv.adapters.inbound.web.generated.api.AuthApi;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "startup.warmup.enabled", havingValue = "true", matchIfMissing = true)
public class LoginWarmup {

  private static final Logger log = LoggerFactory.getLogger(LoginWarmup.class);
  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  private final AuthenticationGateway authentication;
  private final StartupWarmupToken token;
  private final String origin;
  private final HttpClient client;

  @Autowired
  public LoginWarmup(
      AuthenticationGateway authentication,
      StartupWarmupToken token,
      @Value("${cors.allowed-origins}") String[] allowedOrigins) {
    this(
        authentication,
        token,
        Arrays.stream(allowedOrigins)
            .map(String::trim)
            .filter(o -> !o.isEmpty())
            .findFirst()
            .orElse(null),
        HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
  }

  LoginWarmup(
      AuthenticationGateway authentication,
      StartupWarmupToken token,
      String origin,
      HttpClient client) {
    this.authentication = authentication;
    this.token = token;
    this.origin = origin;
    this.client = client;
  }

  @EventListener
  public void onApplicationReady(ApplicationReadyEvent event) {
    if (event.getApplicationContext() instanceof WebServerApplicationContext context
        && context.getWebServer() != null
        && context.getWebServer().getPort() > 0) {
      warmUp(context.getWebServer().getPort());
    }
  }

  void warmUp(int port) {
    long started = System.nanoTime();
    URI login = URI.create("http://127.0.0.1:" + port + AuthApi.PATH_LOGIN);
    if (origin != null) {
      send(
          HttpRequest.newBuilder(login)
              .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
              .header("Origin", origin)
              .header("Access-Control-Request-Method", "POST")
              .header("Access-Control-Request-Headers", "content-type"));
    }
    send(
        HttpRequest.newBuilder(login)
            .POST(HttpRequest.BodyPublishers.ofString("{}"))
            .header("Content-Type", "application/json"));
    try {
      authentication.warmUp();
    } catch (RuntimeException e) {
      log.warn("Aquecimento da conexão com o Auth falhou: {}", e.getMessage());
    }
    log.info(
        "Login aquecido na partida em {} ms; o login vazio recusado pela validação é esperado",
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
  }

  private void send(HttpRequest.Builder request) {
    try {
      client.send(
          request.timeout(TIMEOUT).header(StartupWarmupToken.HEADER, token.value()).build(),
          HttpResponse.BodyHandlers.discarding());
    } catch (IOException e) {
      log.warn("Aquecimento do login falhou: {}", e.toString());
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
    }
  }
}
