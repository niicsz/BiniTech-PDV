package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.model.SaleDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SaleItemDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SaleReturnDTO;
import com.binitech.pdv.utils.enums.Role;
import java.util.List;

final class SaleCosts {

  private SaleCosts() {}

  static SaleDTO visibleTo(Role role, SaleDTO sale) {
    if (sale == null || role.managesStore()) {
      return sale;
    }
    sale.setTotalCost(null);
    sale.setReturnedCost(null);
    hide(sale.getItems());
    if (sale.getReturns() != null) {
      for (SaleReturnDTO saleReturn : sale.getReturns()) {
        saleReturn.setRefundCost(null);
        hide(saleReturn.getItems());
      }
    }
    return sale;
  }

  private static void hide(List<SaleItemDTO> items) {
    if (items != null) {
      items.forEach(item -> item.setCostPrice(null));
    }
  }
}
