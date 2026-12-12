package com.freshmart.strategy;

import com.freshmart.model.K2703107ProductCategory;

import java.math.BigDecimal;

public final class K2703107FruitsPricingStrategy implements K2703107PricingStrategy {
    @Override
    public K2703107ProductCategory category() {
        return K2703107ProductCategory.FRUITS;
    }

    @Override
    public BigDecimal deliveryFee() {
        return new BigDecimal("350.00");
    }

    @Override
    public BigDecimal minimumOrderValue() {
        return new BigDecimal("2500.00");
    }

    @Override
    public BigDecimal discountRate() {
        return new BigDecimal("0.05");
    }

    @Override
    public BigDecimal taxRate() {
        return new BigDecimal("0.05");
    }
}
