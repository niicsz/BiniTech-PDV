package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.StoresApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.AddStoreRequestDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.AddedStoreDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.AuthResponseDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.StoreDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.StoreResultDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.StoreSituationDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.StoresSummaryDTO;
import com.binitech.pdv.application.ports.inbound.AccessLogUseCasePort;
import com.binitech.pdv.application.ports.inbound.AuthUseCasePort;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort.AddedStore;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort.Member;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort.NewStore;
import com.binitech.pdv.application.ports.inbound.TenantUseCasePort;
import com.binitech.pdv.domain.Store;
import com.binitech.pdv.domain.StoresSummary;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StoreController implements StoresApi {

  private static final String BEARER = "Bearer ";

  private final StoreNetworkUseCasePort stores;
  private final AuthenticatedUserProvider userProvider;
  private final AccessLogUseCasePort accessLog;
  private final HttpServletRequest httpRequest;

  public StoreController(
      StoreNetworkUseCasePort stores,
      AuthenticatedUserProvider userProvider,
      AccessLogUseCasePort accessLog,
      HttpServletRequest httpRequest) {
    this.stores = stores;
    this.userProvider = userProvider;
    this.accessLog = accessLog;
    this.httpRequest = httpRequest;
  }

  @Override
  public ResponseEntity<List<StoreDTO>> listStores() {
    Member member = member();
    return ResponseEntity.ok(
        stores.stores(member).stream().map(store -> toDto(store, member)).toList());
  }

  @Override
  public ResponseEntity<AuthResponseDTO> openStoreSession(String storeId) {
    AuthUseCasePort.AuthResult session = stores.switchStore(member(), accessToken(), storeId);
    accessLog.record(
        "STORE_SWITCH",
        session.username(),
        session.tenantId(),
        ClientIpResolver.resolve(httpRequest));
    return ResponseEntity.ok(
        new AuthResponseDTO()
            .accessToken(session.accessToken())
            .refreshToken(session.refreshToken())
            .username(session.username())
            .role(session.role())
            .tenantId(session.tenantId())
            .twoFactorRequired(false));
  }

  @Override
  public ResponseEntity<AddedStoreDTO> addStore(AddStoreRequestDTO request) {
    Member member = member();
    AddedStore added =
        stores.addStore(
            member,
            new NewStore(
                request.getName(),
                request.getPlanId(),
                TenantController.billingCycleOf(request.getBillingCycle()),
                Boolean.TRUE.equals(request.getCopyProducts()),
                new TenantUseCasePort.TermsAcceptance(
                    request.getTermsVersion(), ClientIpResolver.resolve(httpRequest))));
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            new AddedStoreDTO()
                .store(toDto(added.store(), member))
                .copiedProducts(added.copiedProducts()));
  }

  @Override
  public ResponseEntity<StoresSummaryDTO> getStoresSummary(LocalDate startDate, LocalDate endDate) {
    StoresSummary summary = stores.summary(member(), startDate, endDate);
    return ResponseEntity.ok(
        new StoresSummaryDTO()
            .stores(
                summary.stores().stream()
                    .map(
                        store ->
                            new StoreResultDTO()
                                .storeId(store.storeId())
                                .name(store.name())
                                .statement(ReportController.toDto(store.statement())))
                    .toList())
            .total(ReportController.toDto(summary.total())));
  }

  private Member member() {
    return new Member(
        userProvider.getUserId(),
        userProvider.getUsername(),
        userProvider.getTenantId(),
        userProvider.getUserRole());
  }

  private String accessToken() {
    String header = httpRequest.getHeader(HttpHeaders.AUTHORIZATION);
    return header != null && header.startsWith(BEARER) ? header.substring(BEARER.length()) : "";
  }

  private static StoreDTO toDto(Store store, Member member) {
    return new StoreDTO()
        .id(store.id())
        .name(store.name())
        .planId(store.tenant().getPlanId())
        .situation(StoreSituationDTO.fromValue(store.situation().name()))
        .trialEndsAt(store.tenant().getTrialEndsAt())
        .current(store.id().equals(member.tenantId()));
  }
}
