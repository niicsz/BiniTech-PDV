package com.binitech.pdv.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway.SessionIdentity;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantDataPurgePort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.application.usecases.CustomerBackfill;
import com.binitech.pdv.application.usecases.CustomerDirectory;
import com.binitech.pdv.config.DataInitializer;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomerControllerIT {

  private static final String TENANT = "tenant-customers";
  private static final String ANA =
      "{\"name\":\"Ana Conceição\",\"phone\":\"(11) 98888-7777\",\"document\":\"529.982.247-25\"}";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepositoryPort users;
  @Autowired private TenantRepositoryPort tenants;
  @Autowired private ProductRepositoryPort products;
  @Autowired private SaleRepositoryPort sales;
  @Autowired private CustomerDirectory directory;
  @Autowired private TenantDataPurgePort purge;
  @Autowired private MongoTemplate mongo;
  @MockitoBean private AuthenticationGateway authentication;
  @MockitoBean private DataInitializer dataInitializer;

  private String manager;
  private String operator;
  private String seller;
  private String productId;

  @BeforeEach
  void setUp() {
    for (String collection :
        List.of(
            "users",
            "tenants",
            "sales",
            "customers",
            "products",
            "cash_sessions",
            "approvals",
            "approval_settings",
            "manager_pins")) {
      mongo.getDb().getCollection(collection).deleteMany(new Document());
    }
    Tenant tenant = new Tenant();
    tenant.setId(TENANT);
    tenant.setSlug(TENANT);
    tenant.setName("Loja");
    tenant.setPlanId("pro");
    tenant.setStatus(TenantStatus.ACTIVE);
    tenant.setTrialEndsAt(LocalDate.now().plusDays(10));
    tenants.save(tenant);
    manager = token("gabi", Role.TENANT_ADMIN, TENANT);
    operator = token("caixa1", Role.OPERATOR, TENANT);
    seller = token("caixa2", Role.OPERATOR, TENANT);
    Product product = new Product();
    product.setBarcode("789-fiado");
    product.setDescription("Arroz 5kg");
    product.setPrice(50.0);
    product.setStockQuantity(Quantity.of(100));
    product.setActive(true);
    product.setTenantId(TENANT);
    productId = products.save(product).getId();
  }

  private String token(String username, Role role, String tenantId) {
    User user = new User();
    user.setUsername(username);
    user.setRole(role);
    user.setTenantId(tenantId);
    user.setActive(true);
    User saved = users.save(user);
    String token = "token-" + saved.getId();
    when(authentication.session(token))
        .thenReturn(new SessionIdentity(saved.getId(), username, role.name(), tenantId));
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

  private String idOf(ResultActions response) throws Exception {
    return JsonPath.read(response.andReturn().getResponse().getContentAsString(), "$.id");
  }

  private String creditSale(String customer) {
    return """
        {"items":[{"productId":"%s","quantity":1}],
         "payments":[{"method":"CASH","amount":20},{"method":"CREDIARIO","amount":30}],%s}
        """
        .formatted(productId, customer);
  }

  @Test
  @DisplayName("Busca sem acento, por telefone e por documento, só na própria loja")
  void searches() throws Exception {
    String id =
        idOf(
            send(post("/api/customers"), operator, ANA)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phone").value("(11) 98888-7777"))
                .andExpect(jsonPath("$.openCredit").value(0.0)));
    for (String term : List.of("conceicao", "ANA CONC", "98888", "8887777", "529982")) {
      send(get("/api/customers").param("q", term), operator, "")
          .andExpect(jsonPath("$", hasSize(1)))
          .andExpect(jsonPath("$[0].name").value("Ana Conceição"))
          .andExpect(jsonPath("$[0].document").doesNotExist());
    }
    for (String term : List.of("ceicao", "bia", ".*", "77", "$where")) {
      send(get("/api/customers").param("q", term), operator, "")
          .andExpect(status().isOk())
          .andExpect(jsonPath("$", hasSize(0)));
    }
    String stranger = token("outra", Role.TENANT_ADMIN, "outra-loja");
    Tenant other = new Tenant();
    other.setId("outra-loja");
    other.setSlug("outra-loja");
    other.setName("Outra");
    other.setPlanId("free");
    other.setStatus(TenantStatus.ACTIVE);
    tenants.save(other);
    send(get("/api/customers"), stranger, "").andExpect(jsonPath("$", hasSize(0)));
    send(get("/api/customers/" + id), stranger, "").andExpect(status().isNotFound());
    send(put("/api/customers/" + id), stranger, ANA).andExpect(status().isNotFound());
    send(post("/api/customers"), operator, ANA)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("Ana Conceição")));
  }

  @Test
  @DisplayName("Fiado vendido por um caixa e recebido por outro entra no caixa de quem recebeu")
  void receivesCreditFromAnotherCashier() throws Exception {
    String id = idOf(send(post("/api/customers"), operator, ANA));
    String sale =
        idOf(
            send(post("/api/sales"), seller, creditSale("\"customerId\":\"" + id + "\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerName").value("Ana Conceição"))
                .andExpect(jsonPath("$.openCredit").value(30.0)));
    send(get("/api/customers/" + id), operator, "")
        .andExpect(jsonPath("$.openCredit").value(30.0))
        .andExpect(jsonPath("$.openSales[0].saleId").value(sale))
        .andExpect(jsonPath("$.openSales[0].products[0]").value("Arroz 5kg"));
    send(delete("/api/customers/" + id), manager, "").andExpect(status().isBadRequest());

    String receive = "{\"saleIds\":[\"" + sale + "\"],\"method\":\"CASH\"}";
    send(post("/api/sales/credit-payments"), operator, receive)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("Abra o caixa")));
    String cash =
        idOf(
            send(post("/api/cash-sessions"), operator, "{\"openingAmount\":100}")
                .andExpect(status().isCreated()));
    String part =
        "{\"saleIds\":[\""
            + sale
            + "\"],\"method\":\"CASH\",\"amount\":10.5,"
            + "\"requestId\":\"8f0c6a52-3a7e-4a7e-9b1a-1f0d2c3b4a59\"}";
    send(post("/api/sales/credit-payments"), operator, part)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.amount").value(10.5))
        .andExpect(jsonPath("$.remaining").value(19.5));
    send(post("/api/sales/credit-payments"), operator, part)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("já foi registrado")));
    send(get("/api/customers/" + id), operator, "")
        .andExpect(jsonPath("$.openCredit").value(19.5))
        .andExpect(jsonPath("$.openSales[0].amount").value(19.5))
        .andExpect(jsonPath("$.openSales[0].paid").value(10.5));
    send(post("/api/sales/credit-payments"), operator, receive)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.amount").value(19.5))
        .andExpect(jsonPath("$.remaining").value(0.0));
    send(post("/api/sales/credit-payments"), operator, receive).andExpect(status().isBadRequest());

    send(get("/api/cash-sessions/" + cash), manager, "")
        .andExpect(jsonPath("$.summary.expectedCash").value(130.0))
        .andExpect(jsonPath("$.summary.creditReceived[0].amount").value(30.0));
    send(get("/api/cash-sessions/" + cash), operator, "")
        .andExpect(jsonPath("$.summary.creditReceived", hasSize(0)));
    send(get("/api/sales/" + sale), manager, "")
        .andExpect(jsonPath("$.paid").value(true))
        .andExpect(jsonPath("$.creditPayments", hasSize(2)))
        .andExpect(jsonPath("$.creditPayments[1].amount").value(19.5))
        .andExpect(jsonPath("$.creditPayments[1].method").value("CASH"))
        .andExpect(jsonPath("$.creditPayments[1].receivedByName").value("caixa1"));
    send(get("/api/sales/debtors"), manager, "").andExpect(jsonPath("$", hasSize(0)));
    send(delete("/api/customers/" + id), operator, "").andExpect(status().isForbidden());
    send(delete("/api/customers/" + id), manager, "").andExpect(status().isNoContent());
  }

  @Test
  @DisplayName("Venda antiga no fiado vira cadastro uma vez só, e a exclusão da loja apaga tudo")
  void backfillsAndPurges() throws Exception {
    for (String name : List.of("Dona Maria", "Maria Souza")) {
      send(
              post("/api/sales"),
              seller,
              creditSale("\"customerName\":\"" + name + "\",\"customerPhone\":\"11977776666\""))
          .andExpect(status().isCreated());
    }
    mongo.getDb().getCollection("customers").deleteMany(new Document());
    mongo
        .getDb()
        .getCollection("sales")
        .updateMany(new Document(), new Document("$unset", new Document("customerId", "")));

    CustomerBackfill backfill = new CustomerBackfill(sales, directory);
    assertThat(backfill.run()).isEqualTo(2);
    assertThat(backfill.run()).isZero();

    assertThat(mongo.getDb().getCollection("customers").countDocuments()).isEqualTo(1);
    List<Sale> debtors = sales.findDebtorsByTenantId(TENANT);
    assertThat(debtors).extracting(Sale::getCustomerId).doesNotContainNull().hasSize(2);
    assertThat(debtors.get(0).getCustomerId()).isEqualTo(debtors.get(1).getCustomerId());

    purge.purgeTenantData(TENANT);
    assertThat(mongo.getDb().getCollection("customers").countDocuments()).isZero();
  }

  @Test
  @DisplayName("Com a regra ligada, o operador precisa do PIN do gerente para vender no fiado")
  void operatorNeedsApprovalForCredit() throws Exception {
    send(put("/api/approvals/pin"), manager, "{\"pin\":\"482915\"}")
        .andExpect(status().isNoContent());
    send(
            put("/api/approvals/settings"),
            manager,
            "{\"enabled\":true,\"discountLimitPercent\":10,\"guardRemoval\":true,\"reviewOffline\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.guardCredit").value(true));
    String managerId =
        users.findByUsernameAndTenantId("gabi", TENANT).map(User::getId).orElseThrow();
    String customer = "\"customerName\":\"Ana\",\"customerPhone\":\"11988887777\"";

    send(post("/api/sales"), seller, creditSale(customer))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("liberação do gerente")));
    String approval =
        idOf(
            send(
                    post("/api/approvals"),
                    seller,
                    """
                    {"action":"CREDIT","managerId":"%s","pin":"482915","total":30,"customerName":"Ana"}
                    """
                        .formatted(managerId))
                .andExpect(status().isCreated()));
    String approved = creditSale(customer + ",\"creditApprovalId\":\"" + approval + "\"");
    send(post("/api/sales"), seller, approved)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.creditApprovedBy").value("gabi"));
    send(post("/api/sales"), seller, approved).andExpect(status().isBadRequest());
    send(post("/api/sales"), manager, creditSale(customer)).andExpect(status().isCreated());
  }
}
