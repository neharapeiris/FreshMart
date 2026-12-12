package com.freshmart.strategy;

import com.freshmart.model.K2703107ProductCategory;

import java.math.BigDecimal;

public final class K2703107DairyPricingStrategy implements K2703107PricingStrategy {
    @Override
    public K2703107ProductCategory category() {
        return K2703107ProductCategory.DAIRY;
    }

    @Override
    public BigDecimal deliveryFee() {
        return new BigDecimal("400.00");
    }

    @Override
    public BigDecimal minimumOrderValue() {
        return new BigDecimal("3000.00");
    }

    @Override
    public BigDecimal discountRate() {
        return new BigDecimal("0.08");
    }

    @Override
    public BigDecimal taxRate() {
        return new BigDecimal("0.08");
    }
}
