package com.binitech.pdv.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.binitech.pdv.application.ports.outbound.ApprovalRepositoryPort;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway.SessionIdentity;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantDataPurgePort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.config.DataInitializer;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApprovalControllerIT {

  private static final String TENANT = "tenant-approval";
  private static final String PIN = "482915";

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private UserRepositoryPort users;
  @Autowired private TenantRepositoryPort tenants;
  @Autowired private ProductRepositoryPort products;
  @Autowired private ApprovalRepositoryPort approvals;
  @Autowired private TenantDataPurgePort purge;
  @MockitoBean private AuthenticationGateway authentication;
  @MockitoBean private DataInitializer dataInitializer;
  @Autowired private MongoTemplate mongo;

  private User manager;
  private String managerToken;
  private String operatorToken;
  private String productId;

  @BeforeEach
  void setUp() {
    for (String collection :
        List.of("users", "tenants", "sales", "approvals", "approval_settings", "manager_pins")) {
      mongo.getDb().getCollection(collection).drop();
    }
    Tenant tenant = new Tenant();
    tenant.setId(TENANT);
    tenant.setSlug(TENANT);
    tenant.setName("Loja");
    tenant.setPlanId("pro");
    tenant.setStatus(TenantStatus.ACTIVE);
    tenant.setTrialEndsAt(LocalDate.now().plusDays(10));
    tenants.save(tenant);
    manager = user("gabi", Role.TENANT_ADMIN);
    managerToken = token(manager);
    operatorToken = token(user("caixa1", Role.OPERATOR));
    Product product = new Product();
    product.setBarcode("789-approval-" + System.nanoTime());
    product.setDescription("Arroz 5kg");
    product.setPrice(50.0);
    product.setStockQuantity(Quantity.of(100));
    product.setActive(true);
    product.setTenantId(TENANT);
    productId = products.save(product).getId();
  }

  private User user(String username, Role role) {
    User user = new User();
    user.setUsername(username);
    user.setRole(role);
    user.setTenantId(TENANT);
    user.setActive(true);
    return users.save(user);
  }

  private String token(User user) {
    String token = "token-" + user.getUsername();
    when(authentication.session(token))
        .thenReturn(
            new SessionIdentity(
                user.getId(), user.getUsername(), user.getRole().name(), user.getTenantId()));
    return token;
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String token, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .header("Authorization", "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void turnOn() throws Exception {
    send(put("/api/approvals/pin"), managerToken, "{\"pin\":\"" + PIN + "\"}")
        .andExpect(status().isNoContent());
    send(
            put("/api/approvals/settings"),
            managerToken,
            """
            {"enabled":true,"discountLimitPercent":10,"guardRemoval":true,"reviewOffline":true}
            """)
        .andExpect(status().isOk());
  }

  private String approvalRequest(String pin) {
    return """
        {"action":"DISCOUNT","managerId":"%s","pin":"%s","total":100,"discount":30}
        """
        .formatted(manager.getId(), pin);
  }

  private String sale(String extra) {
    return """
        {"items":[{"productId":"%s","quantity":2%s}],
         "payments":[{"method":"CASH","amount":100}],"discount":30%s}
        """
        .formatted(productId, extra.contains("offlineAt") ? ",\"unitPrice\":50" : "", extra);
  }

  @Test
  @DisplayName("O operador só passa do limite com a liberação, que aparece no histórico da loja")
  void discountNeedsApproval() throws Exception {
    turnOn();
    send(post("/api/sales"), operatorToken, sale(""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("liberação do gerente")));

    String approved =
        send(post("/api/approvals"), operatorToken, approvalRequest(PIN))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.managerName").value("gabi"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String approvalId = objectMapper.readTree(approved).get("id").asString();
    String body = sale(",\"approvalId\":\"" + approvalId + "\"");
    send(post("/api/sales"), operatorToken, body)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.approvedBy").value("gabi"));
    send(post("/api/sales"), operatorToken, body).andExpect(status().isBadRequest());

    String today = LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString();
    String history = "/api/approvals?startDate=" + today + "&endDate=" + today;
    mockMvc
        .perform(get(history).header("Authorization", "Bearer " + managerToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].saleId").isNotEmpty())
        .andExpect(jsonPath("$[0].operatorName").value("caixa1"));
    mockMvc
        .perform(get(history).header("Authorization", "Bearer " + operatorToken))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("Cinco PINs errados bloqueiam e o gerente salvar um novo desbloqueia")
  void locksPin() throws Exception {
    turnOn();
    for (int i = 0; i < 5; i++) {
      send(post("/api/approvals"), operatorToken, approvalRequest("999888"))
          .andExpect(status().isBadRequest());
    }
    send(post("/api/approvals"), operatorToken, approvalRequest(PIN))
        .andExpect(status().isTooManyRequests());

    turnOn();
    send(post("/api/approvals"), operatorToken, approvalRequest(PIN))
        .andExpect(status().isCreated());
  }

  @Test
  @DisplayName("Tentativas ao mesmo tempo não passam de cinco, e o bloqueio vence")
  void concurrentAttemptsAreBounded() throws Exception {
    turnOn();
    Instant now = Instant.now();
    Callable<OptionalInt> attempt = () -> approvals.registerAttempt(manager.getId(), TENANT, now);
    int allowed = 0;
    try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
      for (Future<OptionalInt> result :
          pool.invokeAll(IntStream.range(0, 40).mapToObj(i -> attempt).toList())) {
        allowed += result.get().isPresent() ? 1 : 0;
      }
    }
    assertThat(allowed).isEqualTo(5);
    assertThat(approvals.registerAttempt(manager.getId(), TENANT, now.plusSeconds(60))).isEmpty();
    assertThat(approvals.registerAttempt(manager.getId(), TENANT, now.plusSeconds(901)))
        .hasValue(1);
  }

  @Test
  @DisplayName("Venda sem internet acima do limite entra para conferir e o administrador confere")
  void offlineSaleIsReviewed() throws Exception {
    turnOn();
    String created =
        send(
                post("/api/sales"),
                operatorToken,
                sale(
                    ",\"clientSaleId\":\"0b6f3c1e-3d2a-4c55-9a77-2f1e5d8c9b01\",\"offlineAt\":\""
                        + Instant.now().minusSeconds(60)
                        + "\""))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.reviewReason", containsString("R$ 30,00")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String review = "/api/sales/" + objectMapper.readTree(created).get("id").asString() + "/review";
    send(post(review), operatorToken, "").andExpect(status().isForbidden());
    send(post(review), managerToken, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.reviewedBy").value("gabi"))
        .andExpect(jsonPath("$.reviewedAt").isNotEmpty());
    send(post(review), managerToken, "").andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("Excluir a loja apaga regra, PIN e histórico, e só os dela")
  void purgeRemovesApprovals() throws Exception {
    turnOn();
    send(post("/api/approvals"), operatorToken, approvalRequest(PIN))
        .andExpect(status().isCreated());
    mongo.getDb().getCollection("promotions").insertOne(document(TENANT));
    mongo.getDb().getCollection("promotions").insertOne(document("outra"));

    purge.purgeTenantData(TENANT);

    assertThat(approvals.findSettings(TENANT).enabled()).isFalse();
    assertThat(approvals.findUserIdsWithPin(TENANT)).isEmpty();
    assertThat(mongo.getDb().getCollection("approvals").countDocuments()).isZero();
    assertThat(mongo.getDb().getCollection("promotions").countDocuments(document(TENANT))).isZero();
    assertThat(mongo.getDb().getCollection("promotions").countDocuments(document("outra")))
        .isPositive();
  }

  private static Document document(String tenantId) {
    return new Document("tenantId", tenantId);
  }
}
