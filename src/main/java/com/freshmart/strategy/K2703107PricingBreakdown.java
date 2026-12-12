package com.freshmart.strategy;

import com.freshmart.model.K2703107ProductCategory;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** Rounded pricing components; final invoice amount is intentionally not calculated here. */
public record K2703107PricingBreakdown(
        Map<K2703107ProductCategory, BigDecimal> productTotalsByCategory,
        BigDecimal productTotal,
        Map<K2703107ProductCategory, BigDecimal> discountsByCategory,
        BigDecimal discountTotal,
        BigDecimal deliveryFee,
        Map<K2703107ProductCategory, BigDecimal> taxesByCategory,
        BigDecimal taxTotal,
        BigDecimal minimumOrderValue) {

    public K2703107PricingBreakdown {
        productTotalsByCategory = immutableMoneyMap(productTotalsByCategory);
        discountsByCategory = immutableMoneyMap(discountsByCategory);
        taxesByCategory = immutableMoneyMap(taxesByCategory);
    }

    private static Map<K2703107ProductCategory, BigDecimal> immutableMoneyMap(
            Map<K2703107ProductCategory, BigDecimal> values) {
        EnumMap<K2703107ProductCategory, BigDecimal> copy =
                new EnumMap<>(K2703107ProductCategory.class);
        copy.putAll(values);
        return Collections.unmodifiableMap(copy);
    }
}
