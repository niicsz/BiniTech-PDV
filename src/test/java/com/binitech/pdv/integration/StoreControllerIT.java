package com.binitech.pdv.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.binitech.pdv.application.ports.inbound.AuthUseCasePort.AuthResult;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway.SessionIdentity;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.config.DataInitializer;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.LocalDate;
import java.util.List;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StoreControllerIT {

  private static final String TENANT = "tenant-network";
  private static final String OWNER = "dono@loja.com";
  private static final String NEW_STORE =
      """
      {"name":"Filial Bairro","planId":"starter","termsVersion":"2026-12-01","copyProducts":true}
      """;

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepositoryPort users;
  @Autowired private TenantRepositoryPort tenants;
  @Autowired private ProductRepositoryPort products;
  @Autowired private MongoTemplate mongo;
  @MockitoBean private AuthenticationGateway authentication;
  @MockitoBean private DataInitializer dataInitializer;

  private Tenant tenant;
  private String ownerToken;

  @BeforeEach
  void setUp() {
    for (String collection :
        List.of("users", "tenants", "sales", "subscriptions", "access_logs", "products")) {
      mongo.getDb().getCollection(collection).deleteMany(new org.bson.Document());
    }
    tenant = new Tenant();
    tenant.setId(TENANT);
    tenant.setSlug(TENANT);
    tenant.setName("Centro");
    tenant.setPlanId("pro");
    tenant.setBillingEmail(OWNER);
    tenant.setStatus(TenantStatus.ACTIVE);
    tenant.setTrialEndsAt(LocalDate.now().plusDays(5));
    tenants.save(tenant);
    ownerToken = token(user(OWNER, Role.TENANT_ADMIN));
    Product product = new Product();
    product.setBarcode("789-rede");
    product.setDescription("Arroz 5kg");
    product.setPrice(50.0);
    product.setStockQuantity(Quantity.of(100));
    product.setActive(true);
    product.setTenantId(TENANT);
    products.save(product);
  }

  private User user(String username, Role role) {
    User user = new User();
    user.setUsername(username);
    user.setEmail(username);
    user.setRole(role);
    user.setTenantId(TENANT);
    user.setActive(true);
    return users.save(user);
  }

  private String token(User user) {
    String token = "token-" + user.getId();
    when(authentication.session(token))
        .thenReturn(
            new SessionIdentity(user.getId(), user.getUsername(), null, user.getTenantId()));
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

  private Tenant addedStore() {
    return tenants.findNetwork(TENANT).stream()
        .filter(store -> !TENANT.equals(store.getId()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  @DisplayName("Adiciona a loja, copia os produtos e troca a sessão para ela")
  void addsAndSwitches() throws Exception {
    send(post("/api/stores"), ownerToken, NEW_STORE)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.copiedProducts").value(1))
        .andExpect(jsonPath("$.store.name").value("Filial Bairro"))
        .andExpect(jsonPath("$.store.situation").value("TRIAL"))
        .andExpect(jsonPath("$.store.current").value(false));

    Tenant added = addedStore();
    Product copy = products.findByBarcodeAndTenantId("789-rede", added.getId()).orElseThrow();
    assertThat(copy.getStockQuantity()).isEqualByComparingTo("0");
    assertThat(
            products.findByBarcodeAndTenantId("789-rede", TENANT).orElseThrow().getStockQuantity())
        .isEqualByComparingTo("100");
    User membership = users.findByUsernameAndTenantId(OWNER, added.getId()).orElseThrow();
    verify(authentication).link(eq(membership.getId()), anyString(), eq(added.getId()));

    send(get("/api/auth/stores"), ownerToken, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(2)))
        .andExpect(jsonPath("$[0].name").value("Centro"))
        .andExpect(jsonPath("$[0].current").value(true))
        .andExpect(jsonPath("$[1].name").value("Filial Bairro"));

    when(authentication.switchIdentity(ownerToken, membership.getId()))
        .thenReturn(new AuthResult("novo", "renova", OWNER, null, added.getId()));
    send(post("/api/auth/stores/" + added.getId() + "/session"), ownerToken, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").value("novo"))
        .andExpect(jsonPath("$.role").value("TENANT_ADMIN"))
        .andExpect(jsonPath("$.tenantId").value(added.getId()));

    send(get("/api/stores/summary?startDate=2026-12-01&endDate=2026-12-16"), ownerToken, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stores", hasSize(2)))
        .andExpect(jsonPath("$.total.salesCount").value(0));

    send(post("/api/stores"), ownerToken, NEW_STORE)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("já tem uma loja com o nome")));
    send(post("/api/stores"), ownerToken, NEW_STORE.replace("Bairro", "Praia"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("sem assinatura paga")));
  }

  @Test
  @DisplayName("Operador não adiciona loja nem vê o resumo, e só enxerga a própria")
  void operatorIsLimited() throws Exception {
    String operator = token(user("caixa@loja.com", Role.OPERATOR));
    send(post("/api/stores"), operator, NEW_STORE).andExpect(status().isForbidden());
    send(get("/api/stores/summary?startDate=2026-12-01&endDate=2026-12-16"), operator, "")
        .andExpect(status().isForbidden());
    send(get("/api/auth/stores"), operator, "").andExpect(jsonPath("$", hasSize(1)));
    assertThat(tenants.findNetwork(TENANT)).hasSize(1);
  }

  @Test
  @DisplayName("Com o teste encerrado a pessoa ainda lista e troca de loja, mas não cria outra")
  void endedTrialStillLeavesTheStore() throws Exception {
    tenant.setTrialEndsAt(LocalDate.now().minusDays(1));
    tenants.save(tenant);
    send(get("/api/auth/stores"), ownerToken, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].situation").value("TRIAL_ENDED"));
    send(post("/api/stores"), ownerToken, NEW_STORE).andExpect(status().isPaymentRequired());
    send(post("/api/auth/stores/loja-de-outro/session"), ownerToken, "")
        .andExpect(status().isNotFound());
    verify(authentication, never()).switchIdentity(anyString(), anyString());
  }

  @Test
  @DisplayName("Sem sessão nenhuma rota responde")
  void requiresSession() throws Exception {
    mockMvc.perform(get("/api/auth/stores")).andExpect(status().is4xxClientError());
    mockMvc.perform(post("/api/auth/stores/x/session")).andExpect(status().is4xxClientError());
    send(post("/api/stores"), ownerToken, "{\"name\":\"X\",\"planId\":\"free\"}")
        .andExpect(status().isBadRequest());
  }
}
