package com.binitech.pdv.domain;

import java.math.BigDecimal;

public record ScaleLabelMatch(Product product, BigDecimal quantity, ScaleLabel label) {}
