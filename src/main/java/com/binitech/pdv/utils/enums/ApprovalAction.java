package com.binitech.pdv.utils.enums;

public enum ApprovalAction {
  DISCOUNT,
  CREDIT,
  REMOVE_ITEM,
  CLEAR_CART;

  public boolean belongsToSale() {
    return this == DISCOUNT || this == CREDIT;
  }
}
