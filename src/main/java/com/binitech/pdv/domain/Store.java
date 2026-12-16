package com.binitech.pdv.domain;

import com.binitech.pdv.utils.enums.Role;

public record Store(Tenant tenant, Role role, StoreSituation situation) {

  public String id() {
    return tenant.getId();
  }

  public String name() {
    return tenant.getName();
  }

  public boolean reportsTo() {
    return role.managesStore() && situation.isOpen();
  }
}
