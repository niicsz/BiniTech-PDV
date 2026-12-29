package com.binitech.pdv.adapters.outbound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.binitech.pdv.application.ports.outbound.AuthenticationGateway.SessionIdentity;
import com.binitech.pdv.domain.exception.AuthenticationUnavailableException;
import com.binitech.pdv.domain.exception.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class HttpAuthenticationGatewayOutageTest {

  private static final String SESSION_URL = "http://auth:8081/api/auth/session";
  private static final String SESSION_JSON =
      "{\"userId\":\"u1\",\"username\":\"caixa\",\"role\":null,\"tenantId\":\"t1\"}";

  private final MutableClock clock = new MutableClock(Instant.parse("2026-12-18T12:00:00Z"));
  private MockRestServiceServer server;
  private HttpAuthenticationGateway gateway;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder().baseUrl("http://auth:8081");
    server = MockRestServiceServer.bindTo(builder).build();
    gateway =
        new HttpAuthenticationGateway(
            builder.build(),
            Duration.ofSeconds(30),
            Duration.ofHours(4),
            Duration.ofSeconds(15),
            clock);
  }

  private void authAnswers() {
    server
        .expect(once(), requestTo(SESSION_URL))
        .andRespond(withSuccess(SESSION_JSON, MediaType.APPLICATION_JSON));
  }

  private void authDown() {
    server.expect(once(), requestTo(SESSION_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
  }

  @Test
  @DisplayName("Com o Auth fora, a sessão já confirmada continua valendo e o Auth descansa 15 s")
  void confirmedSessionSurvivesOutage() {
    authAnswers();
    authDown();
    authAnswers();

    gateway.session("token-1");
    clock.advance(Duration.ofMinutes(5));
    SessionIdentity during = gateway.session("token-1");
    clock.advance(Duration.ofSeconds(10));
    SessionIdentity stillDuring = gateway.session("token-1");
    clock.advance(Duration.ofSeconds(6));
    SessionIdentity back = gateway.session("token-1");

    assertEquals("u1", during.userId());
    assertEquals(during, stillDuring);
    assertEquals("t1", back.tenantId());
    server.verify();
  }

  @Test
  @DisplayName("Token que o Auth nunca confirmou não entra durante a queda")
  void unknownTokenIsRefused() {
    authDown();
    assertThrows(AuthenticationUnavailableException.class, () -> gateway.session("novo"));
    clock.advance(Duration.ofSeconds(5));
    assertThrows(AuthenticationUnavailableException.class, () -> gateway.session("novo"));
    server.verify();
  }

  @Test
  @DisplayName("Sessão recusada pelo Auth sai da lista e não volta na queda")
  void rejectedSessionIsForgotten() {
    authAnswers();
    server.expect(once(), requestTo(SESSION_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
    authDown();

    gateway.session("token-1");
    clock.advance(Duration.ofMinutes(1));
    assertThrows(BusinessException.class, () -> gateway.session("token-1"));
    clock.advance(Duration.ofMinutes(1));
    assertThrows(AuthenticationUnavailableException.class, () -> gateway.session("token-1"));
    server.verify();
  }

  @Test
  @DisplayName("Depois de 4 horas sem o Auth confirmar, a sessão para de valer")
  void graceExpires() {
    authAnswers();
    authDown();

    gateway.session("token-1");
    clock.advance(Duration.ofHours(4).plusMinutes(1));
    assertThrows(AuthenticationUnavailableException.class, () -> gateway.session("token-1"));
    server.verify();
  }

  @Test
  @DisplayName("Revogar as sessões do usuário vale também durante a queda")
  void revokedSessionIsForgotten() {
    authAnswers();
    server
        .expect(once(), requestTo("http://auth:8081/api/internal/identities/revoke"))
        .andRespond(withStatus(HttpStatus.NO_CONTENT));
    authDown();

    gateway.session("token-1");
    gateway.revokeSessions("u1");
    clock.advance(Duration.ofMinutes(1));
    assertThrows(AuthenticationUnavailableException.class, () -> gateway.session("token-1"));
    server.verify();
  }

  private static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
