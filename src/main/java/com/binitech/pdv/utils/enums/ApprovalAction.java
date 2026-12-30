package com.binitech.pdv.utils.enums;

public enum ApprovalAction {
  DISCOUNT,
  CREDIT,
  REMOVE_ITEM,
  CLEAR_CART,
  CANCEL_SALE;

  public boolean belongsToSale() {
    return this == DISCOUNT || this == CREDIT || this == CANCEL_SALE;
  }
}
