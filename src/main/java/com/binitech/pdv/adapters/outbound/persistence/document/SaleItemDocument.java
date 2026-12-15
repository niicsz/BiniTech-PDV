package com.binitech.pdv.adapters.outbound.persistence.document;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaleItemDocument {

  private String productId;
  private String productDescription;

  @Field(targetType = FieldType.DECIMAL128)
  private BigDecimal quantity;

  private String unit;
  private double unitPrice;
  private double costPrice;
  private double subtotal;
  private double discount;
  private double surcharge;
  private double regularPrice;
  private double promotionDiscount;
  private String promotionId;
  private String promotionName;
}
