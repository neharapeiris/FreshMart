package com.freshmart.strategy;

import com.freshmart.model.K2703107ProductCategory;

import java.math.BigDecimal;

public final class K2703107HouseholdEssentialsPricingStrategy implements K2703107PricingStrategy {
    @Override
    public K2703107ProductCategory category() {
        return K2703107ProductCategory.HOUSEHOLD_ESSENTIALS;
    }

    @Override
    public BigDecimal deliveryFee() {
        return new BigDecimal("500.00");
    }

    @Override
    public BigDecimal minimumOrderValue() {
        return new BigDecimal("4000.00");
    }

    @Override
    public BigDecimal discountRate() {
        return new BigDecimal("0.10");
    }

    @Override
    public BigDecimal taxRate() {
        return new BigDecimal("0.10");
    }
}
