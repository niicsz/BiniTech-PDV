package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.inbound.AuthUseCasePort.AuthResult;
import com.binitech.pdv.application.ports.inbound.SalesResultUseCasePort;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort;
import com.binitech.pdv.application.ports.inbound.TenantUseCasePort;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SubscriptionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.PlanCatalog;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Store;
import com.binitech.pdv.domain.StoreSituation;
import com.binitech.pdv.domain.StoresSummary;
import com.binitech.pdv.domain.StoresSummary.StoreResult;
import com.binitech.pdv.domain.Subscription;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.Slugs;
import com.binitech.pdv.utils.enums.Role;
import com.binitech.pdv.utils.enums.TenantStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class StoreNetworkUseCaseImpl implements StoreNetworkUseCasePort {

  static final int MAX_STORES = 20;
  static final int MAX_UNPAID_STORES = 2;

  private static final Logger log = LoggerFactory.getLogger(StoreNetworkUseCaseImpl.class);
  private static final int COPY_BATCH = 500;
  private static final int SLUG_ATTEMPTS = 100;
  private static final Set<TenantStatus> HIDDEN =
      EnumSet.of(TenantStatus.PENDING_APPROVAL, TenantStatus.REJECTED);

  private final Repositories repositories;
  private final TenantUseCasePort tenantUseCase;
  private final SalesResultUseCasePort salesResults;
  private final AuthenticationGateway authentication;
  private final Clock clock;

  public StoreNetworkUseCaseImpl(
      Repositories repositories,
      TenantUseCasePort tenantUseCase,
      SalesResultUseCasePort salesResults,
      AuthenticationGateway authentication,
      Clock clock) {
    this.repositories = repositories;
    this.tenantUseCase = tenantUseCase;
    this.salesResults = salesResults;
    this.authentication = authentication;
    this.clock = clock;
  }

  public record Repositories(
      TenantRepositoryPort tenants,
      UserRepositoryPort users,
      SubscriptionRepositoryPort subscriptions,
      ProductRepositoryPort products) {}

  @Override
  public List<Store> stores(Member member) {
    if (member.tenantId() == null) {
      return List.of();
    }
    Map<String, User> memberships =
        repositories.users().findAllByUsername(member.username()).stream()
            .filter(user -> user.isActive() && user.getTenantId() != null)
            .collect(Collectors.toMap(User::getTenantId, Function.identity(), (a, _) -> a));
    return network(currentStore(member)).stream()
        .filter(tenant -> memberships.containsKey(tenant.getId()))
        .map(tenant -> toStore(tenant, memberships.get(tenant.getId()).getRole()))
        .toList();
  }

  @Override
  public AddedStore addStore(Member member, NewStore request) {
    requireManager(member.role(), "Só o administrador da loja pode adicionar outra loja.");
    Tenant current = currentStore(member);
    String name = request.name().trim();
    requireRoomFor(network(current), name);
    List<Product> products = productsToCopy(current, request);

    Tenant created =
        tenantUseCase.createTenant(
            name,
            availableSlug(name),
            request.planId(),
            current.getBillingEmail(),
            request.terms());
    try {
      User membership = linkMembership(member, created);
      copyProducts(products, membership);
      created.setNetworkId(current.networkKey());
      created.setContactPhone(current.getContactPhone());
      created.setBillingCycle(request.billingCycle());
      created.startTrial(LocalDate.now(clock));
      created.setStatus(TenantStatus.ACTIVE);
      created.setUpdatedAt(LocalDateTime.now(clock));
      Tenant saved = repositories.tenants().save(created);
      if (log.isInfoEnabled()) {
        log.info(
            "Loja adicionada à conta: tenantId={} loja={} produtos={}",
            LogSanitizer.maskId(current.getId()),
            LogSanitizer.maskId(saved.getId()),
            products.size());
      }
      return new AddedStore(toStore(saved, membership.getRole()), products.size());
    } catch (RuntimeException exception) {
      discard(created);
      throw exception;
    }
  }

  @Override
  public AuthResult switchStore(Member member, String accessToken, String storeId) {
    Store target =
        stores(member).stream()
            .filter(store -> store.id().equals(storeId))
            .findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("Loja", "id", storeId));
    User membership =
        repositories
            .users()
            .findByUsernameAndTenantId(member.username(), target.id())
            .orElseThrow(() -> new ResourceNotFoundException("Loja", "id", storeId));
    AuthResult session = authentication.switchIdentity(accessToken, membership.getId());
    return new AuthResult(
        session.accessToken(),
        session.refreshToken(),
        membership.getUsername(),
        membership.getRole().name(),
        membership.getTenantId());
  }

  @Override
  public StoresSummary summary(Member member, LocalDate startDate, LocalDate endDate) {
    requireManager(member.role(), "Só o administrador da loja vê o resumo das lojas.");
    return StoresSummary.of(
        stores(member).stream()
            .filter(Store::reportsTo)
            .map(
                store ->
                    new StoreResult(
                        store.id(),
                        store.name(),
                        salesResults
                            .salesResult(startDate, endDate, store.id(), store.role())
                            .statement()))
            .toList());
  }

  private static void requireManager(Role role, String message) {
    if (role == null || !role.managesStore()) {
      throw new PermissionDeniedException(message);
    }
  }

  private Tenant currentStore(Member member) {
    return Optional.ofNullable(member.tenantId())
        .flatMap(repositories.tenants()::findById)
        .orElseThrow(() -> new ResourceNotFoundException("Loja", "id", member.tenantId()));
  }

  private List<Tenant> network(Tenant store) {
    return repositories.tenants().findNetwork(store.networkKey()).stream()
        .filter(tenant -> tenant.getDataPurgedAt() == null && !HIDDEN.contains(tenant.getStatus()))
        .sorted(
            Comparator.comparing(
                    Tenant::getCreatedAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(Tenant::getId))
        .toList();
  }

  private Store toStore(Tenant tenant, Role role) {
    boolean paid =
        repositories
            .subscriptions()
            .findByTenantId(tenant.getId())
            .filter(subscription -> subscription.getStatus().keepsAccess())
            .isPresent();
    return new Store(tenant, role, StoreSituation.of(tenant, paid, LocalDate.now(clock)));
  }

  private void requireRoomFor(List<Tenant> network, String name) {
    if (network.stream().anyMatch(store -> name.equalsIgnoreCase(store.getName()))) {
      throw new BusinessException("Você já tem uma loja com o nome " + name + ".");
    }
    if (network.size() >= MAX_STORES) {
      throw new BusinessException("A conta pode ter no máximo " + MAX_STORES + " lojas.");
    }
    if (network.stream().filter(this::neverPaid).count() >= MAX_UNPAID_STORES) {
      throw new BusinessException(
          "Você já tem "
              + MAX_UNPAID_STORES
              + " lojas sem assinatura paga. Assine o plano de uma delas para adicionar outra.");
    }
  }

  private boolean neverPaid(Tenant tenant) {
    return !PlanCatalog.isFree(tenant.getPlanId())
        && tenant.getTrialEndsAt() != null
        && repositories
            .subscriptions()
            .findByTenantId(tenant.getId())
            .filter(StoreNetworkUseCaseImpl::everPaid)
            .isEmpty();
  }

  private static boolean everPaid(Subscription subscription) {
    return subscription.getStatus().keepsAccess() || subscription.getLastPaymentDate() != null;
  }

  private List<Product> productsToCopy(Tenant current, NewStore request) {
    if (!request.copyProducts()) {
      return List.of();
    }
    int limit = PlanCatalog.getLimits(request.planId()).maxProducts();
    long count = repositories.products().countActiveByTenantId(current.getId());
    if (count > limit) {
      throw new BusinessException(
          "Esta loja tem "
              + count
              + " produtos e o plano escolhido aceita até "
              + limit
              + ". Escolha um plano maior ou crie a loja sem copiar os produtos.");
    }
    return repositories.products().findAllActiveByTenantId(current.getId());
  }

  private String availableSlug(String name) {
    String slug = Slugs.of(name);
    if (slug.isBlank()) {
      throw new BusinessException("Use letras ou números no nome da loja.");
    }
    return Stream.concat(
            Stream.of(slug),
            IntStream.rangeClosed(2, SLUG_ATTEMPTS).mapToObj(number -> slug + "-" + number))
        .filter(candidate -> !repositories.tenants().existsBySlug(candidate))
        .findFirst()
        .orElseThrow(() -> new BusinessException("Escolha outro nome para a loja."));
  }

  private User linkMembership(Member member, Tenant store) {
    User actor =
        repositories
            .users()
            .findById(member.userId())
            .orElseThrow(() -> new ResourceNotFoundException("Usuário", "id", member.userId()));
    LocalDateTime now = LocalDateTime.now(clock);
    User membership = new User();
    membership.setUsername(actor.getUsername());
    membership.setName(actor.getName());
    membership.setEmail(actor.getEmail());
    membership.setRole(actor.getRole());
    membership.setTenantId(store.getId());
    membership.setActive(true);
    membership.setCreatedAt(now);
    membership.setUpdatedAt(now);
    return new IdentityProvisioningUseCase(repositories.users(), authentication)
        .link(membership, actor.getId());
  }

  private void copyProducts(List<Product> products, User owner) {
    for (int start = 0; start < products.size(); start += COPY_BATCH) {
      repositories
          .products()
          .saveAll(
              products.subList(start, Math.min(start + COPY_BATCH, products.size())).stream()
                  .map(product -> copyOf(product, owner))
                  .toList());
    }
  }

  private static Product copyOf(Product source, User owner) {
    Product copy = new Product();
    copy.setBarcode(source.getBarcode());
    copy.setDescription(source.getDescription());
    copy.setPrice(source.getPrice());
    copy.setCostPrice(source.getCostPrice());
    copy.setStockQuantity(Quantity.ZERO);
    copy.setUnit(source.getUnit());
    copy.setActive(true);
    copy.setUserId(owner.getId());
    copy.setTenantId(owner.getTenantId());
    copy.setCategory(source.getCategory());
    copy.setNcm(source.getNcm());
    copy.setCfop(source.getCfop());
    copy.setCsosn(source.getCsosn());
    copy.setClassTrib(source.getClassTrib());
    copy.setSimplesActivity(source.getSimplesActivity());
    copy.setDeliveryVisible(source.isDeliveryVisible());
    copy.setPreorder(source.getPreorder());
    return copy;
  }

  private void discard(Tenant store) {
    store.setStatus(TenantStatus.REJECTED);
    store.setBlockReason("Cadastro da loja não concluído");
    store.setUpdatedAt(LocalDateTime.now(clock));
    try {
      repositories.tenants().save(store);
    } catch (RuntimeException exception) {
      log.error(
          "Loja não concluída ficou pendente: tenantId={}",
          LogSanitizer.maskId(store.getId()),
          exception);
    }
  }
}
