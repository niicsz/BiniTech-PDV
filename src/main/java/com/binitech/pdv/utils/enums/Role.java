package com.binitech.pdv.utils.enums;

public enum Role {
  SUPER_ADMIN,
  ADMIN,
  TENANT_ADMIN,
  OPERATOR;

  public boolean managesStore() {
    return this != OPERATOR;
  }
}
