package com.binitech.pdv.integration;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway.SessionIdentity;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.config.DataInitializer;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.SaleReturnRequest;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.utils.enums.RefundMethod;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductSalesSummaryIT {

  private static final String TENANT = "tenant-saida";
  private static final String URL = "/api/sales/products-summary";

  @Autowired private MockMvc mockMvc;
  @Autowired private SaleRepositoryPort saleRepository;
  @Autowired private TenantRepositoryPort tenantRepository;
  @Autowired private UserRepositoryPort userRepository;
  @Autowired private MongoTemplate mongoTemplate;
  @MockitoBean private AuthenticationGateway authentication;
  @MockitoBean private DataInitializer dataInitializer;

  private final String token = "token-saida";

  @BeforeEach
  void setUp() {
    mongoTemplate.getDb().getCollection("sales").deleteMany(new Document());
    Tenant tenant = new Tenant();
    tenant.setId(TENANT);
    tenant.setName("Loja da saída");
    tenant.setStatus(TenantStatus.ACTIVE);
    tenant.setTrialEndsAt(LocalDate.now().plusDays(10));
    tenantRepository.save(tenant);
    User user =
        userRepository
            .findByUsername("saida_admin")
            .orElseGet(
                () -> {
                  User created = new User();
                  created.setUsername("saida_admin");
                  created.setPassword("x");
                  created.setRole(Role.ADMIN);
                  created.setTenantId(TENANT);
                  created.setActive(true);
                  return userRepository.save(created);
                });
    when(authentication.session(token))
        .thenReturn(new SessionIdentity(user.getId(), "saida_admin", "ADMIN", TENANT));
  }

  private Sale buildSale(
      String tenantId, LocalDateTime timestamp, double discount, SaleItem... items) {
    Sale sale = new Sale();
    sale.setTenantId(tenantId);
    sale.setUserId("user-saida");
    sale.setTimestamp(timestamp);
    sale.setDiscount(discount);
    for (SaleItem item : items) {
      sale.addItem(item);
    }
    sale.setPaid(true);
    return sale;
  }

  @Test
  @DisplayName("Devolve uma linha por produto, líquida de desconto e devolução, só da loja")
  void summarizesTenantSales() throws Exception {
    Sale first =
        buildSale(
            TENANT,
            LocalDateTime.of(2026, 11, 2, 10, 0),
            0,
            new SaleItem("p01", "Coca-Cola 2L", 4, 12.50, 7.00));
    first.registerReturn(
        new SaleReturnRequest(Map.of("p01", Quantity.of(1)), RefundMethod.CASH, null, true),
        "r1",
        "user-saida",
        LocalDateTime.of(2026, 11, 3, 9, 0));
    saleRepository.save(first);
    saleRepository.save(
        buildSale(
            TENANT,
            LocalDateTime.of(2026, 11, 5, 18, 0),
            3.00,
            new SaleItem("p02", "Suco", 3, 10.00, 4.00)));
    saleRepository.save(
        buildSale(
            "outra-loja",
            LocalDateTime.of(2026, 11, 5, 18, 0),
            0,
            new SaleItem("p01", "Coca-Cola 2L", 100, 12.50, 7.00)));
    saleRepository.save(
        buildSale(
            TENANT,
            LocalDateTime.of(2026, 11, 20, 18, 0),
            0,
            new SaleItem("p01", "Coca-Cola 2L", 50, 12.50, 7.00)));

    mockMvc
        .perform(
            get(URL)
                .param("startDate", "2026-11-01")
                .param("endDate", "2026-11-07")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].productId").value("p01"))
        .andExpect(jsonPath("$[0].productDescription").value("Coca-Cola 2L"))
        .andExpect(jsonPath("$[0].quantity").value(3))
        .andExpect(jsonPath("$[0].totalAmount").value(37.50))
        .andExpect(jsonPath("$[0].averagePrice").value(12.50))
        .andExpect(jsonPath("$[1].productId").value("p02"))
        .andExpect(jsonPath("$[1].quantity").value(3))
        .andExpect(jsonPath("$[1].totalAmount").value(27.00))
        .andExpect(jsonPath("$[1].averagePrice").value(9.00));
  }

  @Test
  @DisplayName("Período maior que 31 dias responde 400 com mensagem")
  void rejectsLongPeriod() throws Exception {
    mockMvc
        .perform(
            get(URL)
                .param("startDate", "2026-01-01")
                .param("endDate", "2026-02-01")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(containsString("31 dias")));
  }

  @Test
  @DisplayName("Data ausente ou em formato inválido responde 400")
  void rejectsMissingOrMalformedDates() throws Exception {
    mockMvc
        .perform(
            get(URL).param("startDate", "2026-01-01").header("Authorization", "Bearer " + token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(containsString("endDate")));
    mockMvc
        .perform(
            get(URL)
                .param("startDate", "01/11/2026")
                .param("endDate", "2026-11-07")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(containsString("aaaa-mm-dd")));
  }

  @Test
  @DisplayName("Sem login responde 401")
  void requiresAuthentication() throws Exception {
    mockMvc
        .perform(get(URL).param("startDate", "2026-11-01").param("endDate", "2026-11-07"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("A consulta por loja e período usa o índice, sem varrer a coleção")
  void periodQueryUsesTenantTimestampIndex() {
    Document filter =
        new Document("timestamp", new Document("$gte", new Date(0L)).append("$lt", new Date()))
            .append("tenantId", TENANT);
    Document explain =
        mongoTemplate
            .getDb()
            .runCommand(
                new Document("explain", new Document("find", "sales").append("filter", filter))
                    .append("verbosity", "queryPlanner"));
    String winningPlan = explain.get("queryPlanner", Document.class).get("winningPlan").toString();
    assertTrue(winningPlan.contains("IXSCAN"), winningPlan);
    assertTrue(winningPlan.contains("idx_tenantId_timestamp"), winningPlan);
  }
}
