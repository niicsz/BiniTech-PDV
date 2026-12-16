package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.Tenant;
import com.binitech.pdv.domain.exception.BusinessException;

final class StoreNetworkUsers {

  private StoreNetworkUsers() {}

  static void requireAvailable(
      TenantRepositoryPort tenants, UserRepositoryPort users, Tenant tenant, String username) {
    tenants.findNetwork(tenant.networkKey()).stream()
        .filter(other -> !other.getId().equals(tenant.getId()))
        .filter(other -> users.existsByUsernameAndTenantId(username, other.getId()))
        .findFirst()
        .ifPresent(
            other -> {
              throw new BusinessException(
                  "Este e-mail já é usado na loja "
                      + other.getName()
                      + ". Cadastre a pessoa com outro e-mail nesta loja.");
            });
  }
}
