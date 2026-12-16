package com.binitech.pdv.application.usecases;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.inbound.AuthUseCasePort.AuthResult;
import com.binitech.pdv.application.ports.inbound.SalesResultUseCasePort;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort.AddedStore;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort.Member;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort.NewStore;
import com.binitech.pdv.application.ports.inbound.TenantUseCasePort.TermsAcceptance;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.EmailServicePort;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SubscriptionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.IncomeStatement;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.SalesResult;
import com.binitech.pdv.domain.Store;
import com.binitech.pdv.domain.StoreSituation;
import com.binitech.pdv.domain.StoresSummary;
import com.binitech.pdv.domain.StoresSummary.StoreResult;
import com.binitech.pdv.domain.Subscription;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.domain.exception.AuthenticationUnavailableException;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.SubscriptionStatus;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class StoreNetworkUseCaseImplTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
  private static final String OWNER = "dono@loja.com";
  private static final Member OWNER_MEMBER = new Member("u1", OWNER, "t1", Role.TENANT_ADMIN);

  private final TenantRepositoryPort tenants = mock(TenantRepositoryPort.class);
  private final UserRepositoryPort users = mock(UserRepositoryPort.class);
  private final SubscriptionRepositoryPort subscriptions = mock(SubscriptionRepositoryPort.class);
  private final ProductRepositoryPort products = mock(ProductRepositoryPort.class);
  private final SalesResultUseCasePort results = mock(SalesResultUseCasePort.class);
  private final AuthenticationGateway authentication = mock(AuthenticationGateway.class);
  private final Clock clock =
      Clock.fixed(Instant.parse("2026-12-16T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
  private final StoreNetworkUseCaseImpl useCase =
      new StoreNetworkUseCaseImpl(
          new StoreNetworkUseCaseImpl.Repositories(tenants, users, subscriptions, products),
          new TenantUseCaseImpl(tenants, users, authentication, mock(EmailServicePort.class)),
          results,
          authentication,
          clock);

  private final List<Tenant> network = new ArrayList<>();
  private final List<User> memberships = new ArrayList<>();
  private final List<TenantStatus> savedStatuses = new ArrayList<>();

  @BeforeEach
  void setUp() {
    when(tenants.findById(anyString()))
        .thenAnswer(
            invocation ->
                network.stream()
                    .filter(tenant -> tenant.getId().equals(invocation.getArgument(0)))
                    .findFirst());
    when(tenants.findNetwork("t1")).thenReturn(network);
    when(tenants.save(any()))
        .thenAnswer(
            invocation -> {
              Tenant tenant = invocation.getArgument(0);
              if (tenant.getId() == null) {
                tenant.setId("t" + (network.size() + 1));
              }
              savedStatuses.add(tenant.getStatus());
              return tenant;
            });
    when(users.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(users.findAllByUsername(OWNER)).thenReturn(memberships);
    store("t1", "Centro", "pro", null);
    paid("t1");
    member("u1", "t1", Role.TENANT_ADMIN, true);
    when(users.findById("u1")).thenReturn(Optional.of(memberships.getFirst()));
  }

  private Tenant store(String id, String name, String plan, LocalDate trialEnd) {
    Tenant tenant = new Tenant();
    tenant.setId(id);
    tenant.setName(name);
    tenant.setPlanId(plan);
    tenant.setStatus(TenantStatus.ACTIVE);
    tenant.setBillingEmail(OWNER);
    tenant.setContactPhone("11999990000");
    tenant.setTrialEndsAt(trialEnd);
    tenant.setCreatedAt(TODAY.minusDays(30).plusDays(network.size()).atStartOfDay());
    if (!"t1".equals(id)) {
      tenant.setNetworkId("t1");
    }
    network.add(tenant);
    return tenant;
  }

  private void paid(String tenantId) {
    Subscription subscription = new Subscription();
    subscription.setTenantId(tenantId);
    subscription.setStatus(SubscriptionStatus.ACTIVE);
    when(subscriptions.findByTenantId(tenantId)).thenReturn(Optional.of(subscription));
  }

  private User member(String id, String tenantId, Role role, boolean active) {
    User user = new User();
    user.setId(id);
    user.setUsername(OWNER);
    user.setEmail(OWNER);
    user.setName("Dono");
    user.setTenantId(tenantId);
    user.setRole(role);
    user.setActive(active);
    memberships.add(user);
    when(users.findByUsernameAndTenantId(OWNER, tenantId)).thenReturn(Optional.of(user));
    return user;
  }

  private static NewStore newStore(String name, String plan, boolean copy) {
    return new NewStore(
        name, plan, BillingCycle.YEARLY, copy, new TermsAcceptance("2026-12-01", "10.0.0.1"));
  }

  private static Product product(String barcode) {
    Product product = new Product();
    product.setId("p-" + barcode);
    product.setBarcode(barcode);
    product.setDescription("Produto " + barcode);
    product.setPrice(10);
    product.setCostPrice(6);
    product.setStockQuantity(new BigDecimal("42"));
    product.setActive(true);
    product.setTenantId("t1");
    product.setUserId("u1");
    product.setNcm("22030000");
    product.setImageKey("t1/foto.webp");
    product.setDeliveryVisible(true);
    product.setPreorder(true);
    return product;
  }

  @Test
  @DisplayName("Lista só as lojas em que a pessoa tem acesso, com a situação de cada uma")
  void listsStoresWithSituation() {
    store("t2", "Bairro", "starter", TODAY);
    store("t3", "Praia", "starter", TODAY.minusDays(1));
    store("t4", "Serra", "starter", null).setStatus(TenantStatus.BLOCKED);
    store("t5", "Sem acesso", "starter", null);
    store("t6", "Desativada para ele", "starter", null);
    store("t7", "Excluída", "starter", null).setDataPurgedAt(TODAY.atStartOfDay());
    store("t8", "Não concluída", "starter", null).setStatus(TenantStatus.REJECTED);
    for (String id : List.of("t2", "t3", "t4", "t7", "t8")) {
      member("m-" + id, id, Role.TENANT_ADMIN, true);
    }
    member("m-t6", "t6", Role.OPERATOR, false);

    List<Store> stores = useCase.stores(OWNER_MEMBER);

    assertEquals(
        List.of("Centro", "Bairro", "Praia", "Serra"), stores.stream().map(Store::name).toList());
    assertEquals(
        List.of(
            StoreSituation.ACTIVE,
            StoreSituation.TRIAL,
            StoreSituation.TRIAL_ENDED,
            StoreSituation.SUSPENDED),
        stores.stream().map(Store::situation).toList());
  }

  @Test
  @DisplayName("Quem não é de nenhuma loja não vê lista")
  void superAdminHasNoStores() {
    assertTrue(useCase.stores(new Member("root", "root", null, Role.SUPER_ADMIN)).isEmpty());
    verifyNoInteractions(tenants);
  }

  @Test
  @DisplayName("A loja nova começa em teste, ligada à conta e ao acesso de quem criou")
  void addsStoreLinkedToTheOwner() {
    when(tenants.existsBySlug("filial-sao-jose")).thenReturn(true);

    AddedStore added = useCase.addStore(OWNER_MEMBER, newStore("  Filial São José ", "pro", false));

    Tenant created = added.store().tenant();
    assertEquals("Filial São José", created.getName());
    assertEquals("filial-sao-jose-2", created.getSlug());
    assertEquals("t1", created.getNetworkId());
    assertEquals(OWNER, created.getBillingEmail());
    assertEquals("11999990000", created.getContactPhone());
    assertEquals(BillingCycle.YEARLY, created.getBillingCycle());
    assertEquals("2026-12-01", created.getTermsVersion());
    assertEquals("10.0.0.1", created.getTermsAcceptedIp());
    assertEquals(TODAY.plusDays(7), created.getTrialEndsAt());
    assertEquals(StoreSituation.TRIAL, added.store().situation());
    assertEquals(Role.TENANT_ADMIN, added.store().role());
    assertEquals(0, added.copiedProducts());
    assertEquals(List.of(TenantStatus.PENDING_APPROVAL, TenantStatus.ACTIVE), savedStatuses);
    verify(authentication).link(anyString(), eq("u1"), eq("t2"));
    verify(authentication, never()).provision(any(), any(), any(), any(), any());
    verify(products, never()).saveAll(any());
  }

  @Test
  @DisplayName("Uma loja criada a partir da segunda continua na mesma conta")
  void addsFromAnotherStoreOfTheNetwork() {
    store("t2", "Bairro", "pro", null);
    paid("t2");
    User second = member("u2", "t2", Role.TENANT_ADMIN, true);
    when(users.findById("u2")).thenReturn(Optional.of(second));

    AddedStore added =
        useCase.addStore(
            new Member("u2", OWNER, "t2", Role.TENANT_ADMIN), newStore("Praia", "starter", false));

    assertEquals("t1", added.store().tenant().getNetworkId());
    verify(authentication).link(anyString(), eq("u2"), eq("t3"));
  }

  @Test
  @DisplayName("Copia os produtos em lotes, com estoque zerado e sem a foto da outra loja")
  void copiesProductsWithoutStockOrPhoto() {
    List<Product> source =
        IntStream.range(0, 1201).mapToObj(index -> product("789" + index)).toList();
    when(products.countActiveByTenantId("t1")).thenReturn(1201L);
    when(products.findAllActiveByTenantId("t1")).thenReturn(source);
    List<Product> copied = new ArrayList<>();
    when(products.saveAll(any()))
        .thenAnswer(
            invocation -> {
              List<Product> batch = invocation.getArgument(0);
              copied.addAll(batch);
              return batch;
            });

    AddedStore added = useCase.addStore(OWNER_MEMBER, newStore("Bairro", "starter", true));

    assertEquals(1201, added.copiedProducts());
    assertEquals(1201, copied.size());
    verify(products, times(3)).saveAll(any());
    Product copy = copied.getFirst();
    assertNull(copy.getId());
    assertNull(copy.getImageKey());
    assertEquals(0, copy.getStockQuantity().compareTo(Quantity.ZERO));
    assertEquals("t2", copy.getTenantId());
    assertEquals("7890", copy.getBarcode());
    assertEquals(10, copy.getPrice());
    assertEquals(6, copy.getCostPrice());
    assertEquals("22030000", copy.getNcm());
    assertTrue(copy.isActive());
    assertTrue(copy.isDeliveryVisible());
    assertEquals(Boolean.TRUE, copy.getPreorder());
    assertEquals(0, source.getFirst().getStockQuantity().compareTo(new BigDecimal("42")));
  }

  @Test
  @DisplayName("Não copia mais produtos do que o plano escolhido aceita")
  void refusesCopyAboveThePlanLimit() {
    when(products.countActiveByTenantId("t1")).thenReturn(3001L);

    BusinessException error =
        assertThrows(
            BusinessException.class,
            () -> useCase.addStore(OWNER_MEMBER, newStore("Bairro", "starter", true)));

    assertTrue(error.getMessage().contains("3001"));
    verify(tenants, never()).save(any());
  }

  @Test
  @DisplayName("Nome repetido, operador e terceira loja sem pagar são recusados")
  void refusesInvalidStores() {
    assertThrows(
        BusinessException.class,
        () -> useCase.addStore(OWNER_MEMBER, newStore("centro", "pro", false)));
    assertThrows(
        BusinessException.class,
        () -> useCase.addStore(OWNER_MEMBER, newStore("???", "pro", false)));
    Member operator = new Member("u1", OWNER, "t1", Role.OPERATOR);
    assertThrows(
        PermissionDeniedException.class,
        () -> useCase.addStore(operator, newStore("Bairro", "pro", false)));

    store("t2", "Bairro", "starter", TODAY.plusDays(3));
    store("t3", "Praia", "starter", TODAY.minusDays(20));
    BusinessException error =
        assertThrows(
            BusinessException.class,
            () -> useCase.addStore(OWNER_MEMBER, newStore("Serra", "pro", false)));
    assertTrue(error.getMessage().contains("sem assinatura paga"));
    verify(tenants, never()).save(any());

    paid("t3");
    useCase.addStore(OWNER_MEMBER, newStore("Serra", "pro", false));
  }

  @Test
  @DisplayName("A conta tem um número máximo de lojas")
  void limitsTheNumberOfStores() {
    for (int number = 2; number <= StoreNetworkUseCaseImpl.MAX_STORES; number++) {
      store("t" + number, "Loja " + number, "pro", null);
    }
    BusinessException error =
        assertThrows(
            BusinessException.class,
            () -> useCase.addStore(OWNER_MEMBER, newStore("Mais uma", "pro", false)));
    assertTrue(error.getMessage().contains("no máximo 20"));
  }

  @Test
  @DisplayName("Se o acesso não puder ser ligado, a loja é descartada e o erro aparece")
  void discardsStoreWhenLinkFails() {
    doThrow(new AuthenticationUnavailableException())
        .when(authentication)
        .link(anyString(), anyString(), anyString());

    assertThrows(
        AuthenticationUnavailableException.class,
        () -> useCase.addStore(OWNER_MEMBER, newStore("Bairro", "pro", false)));

    assertEquals(List.of(TenantStatus.PENDING_APPROVAL, TenantStatus.REJECTED), savedStatuses);
    verify(users, never()).save(any());
  }

  @Test
  @DisplayName("Trocar de loja usa o acesso da pessoa naquela loja")
  void switchesStore() {
    store("t2", "Bairro", "starter", TODAY.minusDays(1));
    member("u2", "t2", Role.TENANT_ADMIN, true);
    when(authentication.switchIdentity("token", "u2"))
        .thenReturn(new AuthResult("novo", "renova", OWNER, null, "t2"));

    AuthResult session = useCase.switchStore(OWNER_MEMBER, "token", "t2");

    assertEquals(new AuthResult("novo", "renova", OWNER, "TENANT_ADMIN", "t2"), session);
  }

  @Test
  @DisplayName("Não troca para loja de outra conta nem para loja em que o acesso foi desativado")
  void refusesToSwitchOutsideTheNetwork() {
    store("t2", "Bairro", "pro", null);
    member("u2", "t2", Role.TENANT_ADMIN, false);
    member("u9", "t9", Role.TENANT_ADMIN, true);

    assertThrows(
        ResourceNotFoundException.class, () -> useCase.switchStore(OWNER_MEMBER, "token", "t2"));
    assertThrows(
        ResourceNotFoundException.class, () -> useCase.switchStore(OWNER_MEMBER, "token", "t9"));
    verify(authentication, never()).switchIdentity(any(), any());
  }

  @Test
  @DisplayName("O resumo soma as lojas abertas que a pessoa administra")
  void summarizesOpenStores() {
    store("t2", "Bairro", "starter", TODAY);
    store("t3", "Praia", "starter", TODAY.minusDays(1));
    store("t4", "Serra", "pro", null);
    member("u2", "t2", Role.TENANT_ADMIN, true);
    member("u3", "t3", Role.TENANT_ADMIN, true);
    member("u4", "t4", Role.OPERATOR, true);
    LocalDate start = TODAY.minusDays(5);
    when(results.salesResult(start, TODAY, "t1", Role.TENANT_ADMIN))
        .thenReturn(new SalesResult(statement(3, 100.10, 60.05), List.of()));
    when(results.salesResult(start, TODAY, "t2", Role.TENANT_ADMIN))
        .thenReturn(new SalesResult(statement(2, 0.20, 0.10), List.of()));

    StoresSummary summary = useCase.summary(OWNER_MEMBER, start, TODAY);

    assertEquals(
        List.of("Centro", "Bairro"), summary.stores().stream().map(StoreResult::name).toList());
    assertEquals(5, summary.total().salesCount());
    assertEquals(100.30, summary.total().netRevenue());
    assertEquals(60.15, summary.total().costOfGoods());
    assertEquals(40.15, summary.total().grossProfit());
    verify(results, never()).salesResult(any(), any(), eq("t3"), any());
    verify(results, never()).salesResult(any(), any(), eq("t4"), any());
  }

  @Test
  @DisplayName("Operador não vê o resumo das lojas")
  void operatorCannotSeeSummary() {
    Member operator = new Member("u1", OWNER, "t1", Role.OPERATOR);
    assertThrows(PermissionDeniedException.class, () -> useCase.summary(operator, TODAY, TODAY));
    verifyNoInteractions(results);
  }

  @Test
  @DisplayName("Plano grátis e assinatura paga contam como loja ativa")
  void situationOfPaidAndFreeStores() {
    Tenant free = store("t2", "Cortesia", "free", TODAY.minusDays(90));
    Tenant trial = store("t3", "Teste", "pro", TODAY.minusDays(90));
    assertEquals(StoreSituation.ACTIVE, StoreSituation.of(free, false, TODAY));
    assertEquals(StoreSituation.ACTIVE, StoreSituation.of(trial, true, TODAY));
    assertFalse(StoreSituation.of(trial, false, TODAY).isOpen());
  }

  private static IncomeStatement statement(int count, double net, double cost) {
    return new IncomeStatement(count, net, 0, 0, 0, 0, net, cost, 0, net - cost, 0, 0);
  }
}
