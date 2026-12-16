package com.binitech.pdv.application.ports.inbound;

import com.binitech.pdv.domain.Store;
import com.binitech.pdv.domain.StoresSummary;
import com.binitech.pdv.utils.enums.BillingCycle;
import com.binitech.pdv.utils.enums.Role;
import java.time.LocalDate;
import java.util.List;

public interface StoreNetworkUseCasePort {

  List<Store> stores(Member member);

  AddedStore addStore(Member member, NewStore store);

  AuthUseCasePort.AuthResult switchStore(Member member, String accessToken, String storeId);

  StoresSummary summary(Member member, LocalDate startDate, LocalDate endDate);

  record Member(String userId, String username, String tenantId, Role role) {}

  record NewStore(
      String name,
      String planId,
      BillingCycle billingCycle,
      boolean copyProducts,
      TenantUseCasePort.TermsAcceptance terms) {}

  record AddedStore(Store store, int copiedProducts) {}
}
