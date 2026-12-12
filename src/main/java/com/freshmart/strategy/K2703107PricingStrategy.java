package com.freshmart.strategy;

import com.freshmart.model.K2703107ProductCategory;

import java.math.BigDecimal;

/** Supplies the category-specific pricing rules used by the pricing service. */
public interface K2703107PricingStrategy {
    K2703107ProductCategory category();

    BigDecimal deliveryFee();

    BigDecimal minimumOrderValue();

    BigDecimal discountRate();

    BigDecimal taxRate();
}
