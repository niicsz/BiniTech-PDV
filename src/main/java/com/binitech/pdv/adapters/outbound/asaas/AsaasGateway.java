package com.binitech.pdv.adapters.outbound.asaas;

import com.binitech.pdv.application.ports.outbound.BillingGatewayException;
import com.binitech.pdv.application.ports.outbound.BillingGatewayPort;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class AsaasGateway implements BillingGatewayPort {

  private static final Logger log = LoggerFactory.getLogger(AsaasGateway.class);
  private static final DateTimeFormatter DUE_DATE_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
  private static final int CHECKOUT_MINUTES_TO_EXPIRE = 60;
  private static final int MAX_SUBSCRIPTIONS = 100;

  private final AsaasProperties properties;
  private final RestClient client;
  private final ZoneId businessZone;

  public AsaasGateway(
      AsaasProperties properties,
      RestClient.Builder restClientBuilder,
      @Value("${app.business-time-zone:America/Sao_Paulo}") String businessTimeZone) {
    this.properties = properties;
    this.businessZone = ZoneId.of(businessTimeZone);
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofSeconds(5));
    factory.setReadTimeout(Duration.ofSeconds(15));
    this.client =
        restClientBuilder
            .baseUrl(properties.getBaseUrl())
            .defaultHeader("access_token", properties.getApiKey())
            .defaultHeader(HttpHeaders.USER_AGENT, "BiniTech-PDV/1.0")
            .requestFactory(factory)
            .build();
    if (!properties.isConfigured()) {
      log.warn(
          "ASAAS_API_KEY ausente; checkout/faturas online desabilitados "
              + "(use a ativação manual no painel).");
    }
  }

  @Override
  public boolean isConfigured() {
    return properties.isConfigured();
  }

  @Override
  public boolean isValidWebhookToken(String token) {
    return properties.isValidWebhookToken(token);
  }

  @Override
  public CheckoutSession createSubscriptionCheckout(
      Tenant tenant,
      String planName,
      BigDecimal value,
      BillingCycle cycle,
      String successUrl,
      String cancelUrl) {
    BillingCycle billingCycle = BillingCycle.orMonthly(cycle);
    String period = billingCycle == BillingCycle.YEARLY ? "anual" : "mensal";
    String firstDueDate = LocalDateTime.now(businessZone).plusMinutes(5).format(DUE_DATE_FORMAT);
    return createCheckout(
        new CheckoutRequest(
            List.of("CREDIT_CARD"),
            List.of("RECURRENT"),
            CHECKOUT_MINUTES_TO_EXPIRE,
            tenant.getId(),
            new Callback(successUrl, cancelUrl, cancelUrl),
            List.of(
                new Item(
                    "BiniTech PDV " + planName,
                    "Assinatura " + period + " do plano " + planName + " — " + tenant.getName(),
                    1,
                    value)),
            new SubscriptionRule(billingCycle.name(), firstDueDate)));
  }

  @Override
  public CheckoutSession createPixCheckout(
      Tenant tenant,
      String planName,
      BigDecimal value,
      BillingCycle cycle,
      String successUrl,
      String cancelUrl) {
    String description =
        BillingCycle.orMonthly(cycle) == BillingCycle.YEARLY
            ? "12 meses do plano " + planName + " (Pix) — " + tenant.getName()
            : "Mensalidade do plano " + planName + " (Pix) — " + tenant.getName();
    return createCheckout(
        new CheckoutRequest(
            List.of("PIX"),
            List.of("DETACHED"),
            CHECKOUT_MINUTES_TO_EXPIRE,
            tenant.getId(),
            new Callback(successUrl, cancelUrl, cancelUrl),
            List.of(new Item("BiniTech PDV " + planName, description, 1, value)),
            null));
  }

  private CheckoutSession createCheckout(CheckoutRequest request) {
    try {
      CheckoutResponse response =
          client
              .post()
              .uri("/checkouts")
              .contentType(MediaType.APPLICATION_JSON)
              .body(request)
              .retrieve()
              .body(CheckoutResponse.class);
      if (response == null || response.id() == null) {
        throw new BillingGatewayException("Asaas não retornou o id do checkout", null);
      }
      String url =
          response.link() != null && !response.link().isBlank()
              ? response.link()
              : properties.checkoutUrl(response.id());
      return new CheckoutSession(response.id(), url);
    } catch (RestClientResponseException e) {
      throw new BillingGatewayException(
          "Asaas recusou o checkout: HTTP "
              + e.getStatusCode().value()
              + " "
              + truncate(e.getResponseBodyAsString()),
          e);
    } catch (RestClientException e) {
      throw new BillingGatewayException("Falha ao criar checkout no Asaas", e);
    }
  }

  private String truncate(String value) {
    if (value == null) {
      return "";
    }
    return value.length() > 500 ? value.substring(0, 500) : value;
  }

  @Override
  public void cancelSubscription(String subscriptionId) {
    try {
      client.delete().uri("/subscriptions/{id}", subscriptionId).retrieve().toBodilessEntity();
    } catch (RestClientResponseException e) {
      throw new BillingGatewayException(
          "Asaas recusou o cancelamento da assinatura: HTTP "
              + e.getStatusCode().value()
              + " "
              + truncate(e.getResponseBodyAsString()),
          e);
    } catch (RestClientException e) {
      throw new BillingGatewayException("Falha ao cancelar a assinatura no Asaas", e);
    }
  }

  @Override
  public void updateNextDueDate(String subscriptionId, LocalDate nextDueDate) {
    try {
      client
          .post()
          .uri("/subscriptions/{id}", subscriptionId)
          .contentType(MediaType.APPLICATION_JSON)
          .body(new NextDueDateUpdate(nextDueDate.toString()))
          .retrieve()
          .toBodilessEntity();
    } catch (RestClientResponseException e) {
      throw new BillingGatewayException(
          "Asaas recusou a nova data de cobrança da assinatura: HTTP "
              + e.getStatusCode().value()
              + " "
              + truncate(e.getResponseBodyAsString()),
          e);
    } catch (RestClientException e) {
      throw new BillingGatewayException(
          "Falha ao mudar a data de cobrança da assinatura no Asaas", e);
    }
  }

  @Override
  public List<String> findActiveSubscriptionIds(String customerId) {
    try {
      Page<IdOnly> page =
          client
              .get()
              .uri(
                  uri ->
                      uri.path("/subscriptions")
                          .queryParam("customer", customerId)
                          .queryParam("status", "ACTIVE")
                          .queryParam("limit", MAX_SUBSCRIPTIONS)
                          .build())
              .retrieve()
              .body(new ParameterizedTypeReference<Page<IdOnly>>() {});
      return page == null || page.data() == null
          ? List.of()
          : page.data().stream().map(IdOnly::id).toList();
    } catch (RestClientException e) {
      throw new BillingGatewayException("Falha ao consultar assinaturas no Asaas", e);
    }
  }

  @Override
  public Optional<String> findOpenPaymentUrl(String subscriptionId) {
    for (String status : List.of("OVERDUE", "PENDING")) {
      Optional<String> url = findPaymentUrl(subscriptionId, status);
      if (url.isPresent()) {
        return url;
      }
    }
    return Optional.empty();
  }

  private Optional<String> findPaymentUrl(String subscriptionId, String status) {
    try {
      Page<PaymentSummary> page =
          client
              .get()
              .uri(
                  uri ->
                      uri.path("/payments")
                          .queryParam("subscription", subscriptionId)
                          .queryParam("status", status)
                          .queryParam("limit", 1)
                          .build())
              .retrieve()
              .body(new ParameterizedTypeReference<Page<PaymentSummary>>() {});
      return firstOf(page).map(PaymentSummary::invoiceUrl);
    } catch (RestClientException e) {
      throw new BillingGatewayException("Falha ao consultar cobranças no Asaas", e);
    }
  }

  private <T> Optional<T> firstOf(Page<T> page) {
    if (page == null || page.data() == null || page.data().isEmpty()) {
      return Optional.empty();
    }
    return Optional.ofNullable(page.data().get(0));
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record CheckoutRequest(
      List<String> billingTypes,
      List<String> chargeTypes,
      int minutesToExpire,
      String externalReference,
      Callback callback,
      List<Item> items,
      SubscriptionRule subscription) {}

  record Callback(String successUrl, String cancelUrl, String expiredUrl) {}

  record Item(String name, String description, int quantity, BigDecimal value) {}

  record SubscriptionRule(String cycle, String nextDueDate) {}

  record CheckoutResponse(String id, String link) {}

  record Page<T>(List<T> data) {}

  record IdOnly(String id) {}

  record NextDueDateUpdate(String nextDueDate) {}

  record PaymentSummary(String id, String invoiceUrl) {}
}
