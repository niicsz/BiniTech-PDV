package com.binitech.pdv.adapters.outbound;

import com.binitech.pdv.application.ports.inbound.AuthUseCasePort.AuthResult;
import com.binitech.pdv.application.ports.inbound.AuthUseCasePort.LoginOutcome;
import com.binitech.pdv.application.ports.inbound.AuthUseCasePort.TwoFactorChallenge;
import com.binitech.pdv.application.ports.inbound.AuthUseCasePort.TwoFactorSetup;
import com.binitech.pdv.application.ports.inbound.AuthUseCasePort.TwoFactorStatus;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.domain.exception.AuthenticationUnavailableException;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.SessionRejectedException;
import com.binitech.pdv.domain.exception.TwoFactorException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

public class HttpAuthenticationGateway implements AuthenticationGateway {
  private static final Logger log = LoggerFactory.getLogger(HttpAuthenticationGateway.class);
  private static final String IDENTITY_ID = "identityId";

  private static final int MAX_CACHED_SESSIONS = 50_000;
  private static final Duration OUTAGE_WARNING_EVERY = Duration.ofMinutes(1);
  private static final Logger log = LoggerFactory.getLogger(HttpAuthenticationGateway.class);

  private final RestClient client;
  private final Cache<String, SessionIdentity> sessions;
  private final Cache<String, SessionIdentity> confirmed;
  private final Duration retryAfter;
  private final Duration outageGrace;
  private final Clock clock;
  private final AtomicReference<Instant> authDownUntil = new AtomicReference<>(Instant.MIN);
  private final AtomicReference<Instant> lastOutageWarning = new AtomicReference<>(Instant.MIN);

  public HttpAuthenticationGateway(RestClient client) {
    this(client, Duration.ZERO);
  }

  public HttpAuthenticationGateway(RestClient client, Duration sessionCacheTtl) {
    this(client, sessionCacheTtl, Duration.ZERO, Duration.ZERO, Clock.systemUTC());
  }

  public HttpAuthenticationGateway(
      RestClient client,
      Duration sessionCacheTtl,
      Duration outageGrace,
      Duration retryAfter,
      Clock clock) {
    this.client = client;
    this.clock = clock;
    this.retryAfter = retryAfter;
    this.outageGrace = outageGrace;
    Ticker ticker = () -> TimeUnit.MILLISECONDS.toNanos(clock.millis());
    this.sessions = cache(sessionCacheTtl, ticker);
    this.confirmed = cache(outageGrace, ticker);
  }

  private static Cache<String, SessionIdentity> cache(Duration ttl, Ticker ticker) {
    return ttl.isZero() || ttl.isNegative()
        ? null
        : Caffeine.newBuilder()
            .expireAfterWrite(ttl)
            .maximumSize(MAX_CACHED_SESSIONS)
            .ticker(ticker)
            .build();
  }

  private static String sessionKey(String accessToken) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(accessToken.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 indisponível", e);
    }
  }

  private void forgetSessions(Predicate<SessionIdentity> matcher) {
    if (sessions != null) {
      sessions.asMap().values().removeIf(matcher);
    }
    if (confirmed != null) {
      confirmed.asMap().values().removeIf(matcher);
    }
  }

  @Override
  public LoginOutcome login(String username, String password, String tenantId) {
    LoginResponse response =
        invoke(
            () ->
                client
                    .post()
                    .uri("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new LoginRequest(username, password, tenantId))
                    .retrieve()
                    .body(LoginResponse.class));
    if (Boolean.TRUE.equals(response.twoFactorRequired())) {
      if (response.challengeToken() == null || response.expiresAt() == null) {
        throw new AuthenticationUnavailableException();
      }
      return new TwoFactorChallenge(response.challengeToken(), instant(response.expiresAt()));
    }
    return new AuthResult(
        response.accessToken(),
        response.refreshToken(),
        response.username(),
        response.role(),
        response.tenantId());
  }

  @Override
  public AuthResult completeTwoFactorLogin(String challengeToken, String code) {
    return invoke(
        () ->
            client
                .post()
                .uri("/api/auth/login/two-factor")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("challengeToken", challengeToken, "code", code))
                .retrieve()
                .body(AuthResult.class));
  }

  @Override
  public TwoFactorStatus twoFactorStatus(String accessToken) {
    StatusResponse response =
        invoke(
            () ->
                client
                    .get()
                    .uri("/api/auth/two-factor")
                    .headers(h -> h.setBearerAuth(accessToken))
                    .retrieve()
                    .body(StatusResponse.class));
    return new TwoFactorStatus(
        response.enabled(), instant(response.lockedUntil()), response.recoveryCodesRemaining());
  }

  @Override
  public TwoFactorSetup setupTwoFactor(String accessToken) {
    return invoke(
        () ->
            client
                .post()
                .uri("/api/auth/two-factor/setup")
                .headers(h -> h.setBearerAuth(accessToken))
                .retrieve()
                .body(TwoFactorSetup.class));
  }

  @Override
  public List<String> enableTwoFactor(String accessToken, String code) {
    return recoveryCodes("/api/auth/two-factor/enable", accessToken, code);
  }

  @Override
  public List<String> regenerateRecoveryCodes(String accessToken, String code) {
    return recoveryCodes("/api/auth/two-factor/recovery-codes", accessToken, code);
  }

  private List<String> recoveryCodes(String path, String accessToken, String code) {
    RecoveryCodesResponse response =
        invoke(
            () ->
                client
                    .post()
                    .uri(path)
                    .headers(h -> h.setBearerAuth(accessToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("code", code))
                    .retrieve()
                    .body(RecoveryCodesResponse.class));
    return response.recoveryCodes() == null ? List.of() : response.recoveryCodes();
  }

  @Override
  public void disableTwoFactor(String accessToken, String code) {
    twoFactorCode("/api/auth/two-factor/disable", accessToken, code);
  }

  private void twoFactorCode(String path, String accessToken, String code) {
    invoke(
        () ->
            client
                .post()
                .uri(path)
                .headers(h -> h.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", code))
                .retrieve()
                .toBodilessEntity());
  }

  private static Instant instant(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return Instant.parse(value);
    } catch (java.time.format.DateTimeParseException exception) {
      throw new AuthenticationUnavailableException();
    }
  }

  @Override
  public AuthResult refresh(String refreshToken) {
    try {
      return invoke(
          () ->
              client
                  .post()
                  .uri("/api/auth/refresh")
                  .contentType(MediaType.APPLICATION_JSON)
                  .body(Map.of("refreshToken", refreshToken))
                  .retrieve()
                  .body(AuthResult.class));
    } catch (BusinessException rejected) {
      throw new SessionRejectedException();
    }
  }

  @Override
  public void logout(String accessToken) {
    if (sessions != null) {
      sessions.invalidate(sessionKey(accessToken));
    }
    if (confirmed != null) {
      confirmed.invalidate(sessionKey(accessToken));
    }
    invoke(
        () ->
            client
                .post()
                .uri("/api/auth/logout")
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .toBodilessEntity());
  }

  @Override
  public SessionIdentity session(String accessToken) {
    if (sessions == null && confirmed == null) {
      return fetchSession(accessToken);
    }
    String key = sessionKey(accessToken);
    SessionIdentity cached = sessions == null ? null : sessions.getIfPresent(key);
    if (cached != null) {
      return cached;
    }
    if (clock.instant().isBefore(authDownUntil.get())) {
      return confirmedDuringOutage(key);
    }
    try {
      SessionIdentity identity = fetchSession(accessToken);
      remember(key, identity);
      return identity;
    } catch (AuthenticationUnavailableException unavailable) {
      if (!retryAfter.isZero() && !retryAfter.isNegative()) {
        authDownUntil.set(clock.instant().plus(retryAfter));
      }
      return confirmedDuringOutage(key);
    } catch (BusinessException rejected) {
      if (confirmed != null) {
        confirmed.invalidate(key);
      }
      throw rejected;
    }
  }

  private void remember(String key, SessionIdentity identity) {
    if (sessions != null) {
      sessions.put(key, identity);
    }
    if (confirmed != null) {
      confirmed.put(key, identity);
    }
  }

  private SessionIdentity confirmedDuringOutage(String key) {
    SessionIdentity identity = confirmed == null ? null : confirmed.getIfPresent(key);
    if (identity == null) {
      throw new AuthenticationUnavailableException();
    }
    Instant now = clock.instant();
    Instant last = lastOutageWarning.get();
    if (now.isAfter(last.plus(OUTAGE_WARNING_EVERY))
        && lastOutageWarning.compareAndSet(last, now)) {
      log.warn("Auth fora do ar: aceitando sessões já confirmadas por até {}", outageGrace);
    }
    return identity;
  }

  private SessionIdentity fetchSession(String accessToken) {
    return invoke(
        () ->
            client
                .get()
                .uri("/api/auth/session")
                .headers(h -> h.setBearerAuth(accessToken))
                .retrieve()
                .body(SessionIdentity.class));
  }

  @Override
  public void provision(
      String id, String username, String password, String tenantId, String recoveryEmail) {
    post("/provision", new Provision(id, username, password, tenantId, recoveryEmail));
  }

  @Override
  public void link(String id, String ownerId, String tenantId) {
    post("/link", Map.of(IDENTITY_ID, id, "ownerIdentityId", ownerId, "tenantId", tenantId));
  }

  @Override
  public AuthResult switchIdentity(String accessToken, String identityId) {
    AuthResult result =
        invoke(
            () ->
                client
                    .post()
                    .uri("/api/internal/identities/switch")
                    .headers(h -> h.setBearerAuth(accessToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(IDENTITY_ID, identityId))
                    .retrieve()
                    .body(AuthResult.class));
    if (sessions != null) {
      sessions.invalidate(sessionKey(accessToken));
    }
    return result;
  }

  @Override
  public void changePassword(String id, String currentPassword, String newPassword) {
    forgetSessions(identity -> id.equals(identity.userId()));
    post(
        "/change-password",
        Map.of(IDENTITY_ID, id, "currentPassword", currentPassword, "newPassword", newPassword));
  }

  @Override
  public void revokeSessions(String id) {
    forgetSessions(identity -> id.equals(identity.userId()));
    post("/revoke", Map.of(IDENTITY_ID, id));
  }

  @Override
  public boolean resetTwoFactor(String identityId) {
    forgetSessions(identity -> identityId.equals(identity.userId()));
    TwoFactorResetResponse response =
        invoke(
            () ->
                client
                    .post()
                    .uri("/api/internal/identities/two-factor/reset")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(IDENTITY_ID, identityId))
                    .retrieve()
                    .body(TwoFactorResetResponse.class));
    return response.reset();
  }

  @Override
  public void purgeTenant(String tenantId) {
    forgetSessions(identity -> tenantId.equals(identity.tenantId()));
    post("/purge-tenant", Map.of("tenantId", tenantId));
  }

  @Override
  public void warmUp() {
    try {
      client.get().uri("/actuator/health").retrieve().toBodilessEntity();
    } catch (RestClientException exception) {
      log.debug("Auth indisponível no aquecimento: {}", exception.getMessage());
    }
  }

  @Override
  public java.util.Optional<RecoveryDelivery> requestRecovery(String username) {
    var response =
        invoke(
            () ->
                client
                    .post()
                    .uri("/api/internal/identities/recovery")
                    .body(Map.of("username", username))
                    .retrieve()
                    .toEntity(RecoveryDelivery.class));
    return java.util.Optional.ofNullable(response.getBody());
  }

  @Override
  public void resetPassword(String token, String newPassword) {
    post("/reset-password", Map.of("token", token, "newPassword", newPassword));
  }

  private void post(String path, Object body) {
    invoke(
        () ->
            client
                .post()
                .uri("/api/internal/identities" + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity());
  }

  private record Provision(
      String identityId, String username, String password, String tenantId, String recoveryEmail) {}

  private <T> T invoke(Supplier<T> operation) {
    try {
      T result = operation.get();
      if (result == null) {
        throw new AuthenticationUnavailableException();
      }
      return result;
    } catch (RestClientResponseException exception) {
      int status = exception.getStatusCode().value();
      if (status == 409 || status == 422 || status == 423) {
        throw twoFactorError(status, exception);
      }
      if (exception.getStatusCode().value() == 401) {
        throw new BusinessException("Credenciais ou sessão inválidas.");
      }
      if (exception.getStatusCode().value() == 400) {
        throw new BusinessException("Dados de autenticação inválidos.");
      }
      throw new AuthenticationUnavailableException();
    } catch (RestClientException exception) {
      throw new AuthenticationUnavailableException();
    }
  }

  private TwoFactorException twoFactorError(int status, RestClientResponseException exception) {
    AuthError body = null;
    try {
      body = exception.getResponseBodyAs(AuthError.class);
    } catch (RuntimeException ignored) {
      body = null;
    }
    String code =
        body != null && body.code() != null
            ? body.code()
            : switch (status) {
              case 423 -> "TWO_FACTOR_LOCKED";
              case 422 -> "INVALID_TWO_FACTOR_CODE";
              default -> "TWO_FACTOR_CONFLICT";
            };
    String message =
        body != null && body.message() != null
            ? body.message()
            : switch (status) {
              case 423 -> "Usuário bloqueado temporariamente por tentativas inválidas.";
              case 422 -> "Código de verificação inválido.";
              default -> "Estado do segundo fator não permite esta operação.";
            };
    Instant lockedUntil;
    try {
      lockedUntil = body == null ? null : instant(body.lockedUntil());
    } catch (AuthenticationUnavailableException invalidDate) {
      lockedUntil = null;
    }
    return new TwoFactorException(
        status, code, message, body == null ? null : body.remainingAttempts(), lockedUntil);
  }

  private record LoginRequest(String username, String password, String tenantId) {}

  private record LoginResponse(
      String accessToken,
      String refreshToken,
      String username,
      String role,
      String tenantId,
      Boolean twoFactorRequired,
      String challengeToken,
      String expiresAt) {}

  private record StatusResponse(boolean enabled, String lockedUntil, int recoveryCodesRemaining) {}

  private record RecoveryCodesResponse(List<String> recoveryCodes) {}

  private record TwoFactorResetResponse(boolean reset) {}

  private record AuthError(
      String code, String message, Integer remainingAttempts, String lockedUntil) {}
}
