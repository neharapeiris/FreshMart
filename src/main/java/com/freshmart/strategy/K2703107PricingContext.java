package com.freshmart.strategy;

import com.freshmart.model.K2703107ProductCategory;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Selects the pricing strategy that applies to a product category. */
public final class K2703107PricingContext {
    private final Map<K2703107ProductCategory, K2703107PricingStrategy> strategies;

    public K2703107PricingContext() {
        this(List.of(
                new K2703107VegetablesPricingStrategy(),
                new K2703107FruitsPricingStrategy(),
                new K2703107DairyPricingStrategy(),
                new K2703107HouseholdEssentialsPricingStrategy()));
    }

    public K2703107PricingContext(List<K2703107PricingStrategy> strategies) {
        Objects.requireNonNull(strategies, "Pricing strategies are required.");
        Map<K2703107ProductCategory, K2703107PricingStrategy> byCategory =
                new EnumMap<>(K2703107ProductCategory.class);
        for (K2703107PricingStrategy strategy : strategies) {
            Objects.requireNonNull(strategy, "Pricing strategy is required.");
            if (byCategory.putIfAbsent(strategy.category(), strategy) != null) {
                throw new IllegalArgumentException(
                        "A pricing strategy is already registered for " + strategy.category() + ".");
            }
        }
        for (K2703107ProductCategory category : K2703107ProductCategory.values()) {
            if (!byCategory.containsKey(category)) {
                throw new IllegalArgumentException("No pricing strategy for " + category + ".");
            }
        }
        this.strategies = Map.copyOf(byCategory);
    }

    public K2703107PricingStrategy strategyFor(K2703107ProductCategory category) {
        Objects.requireNonNull(category, "Product category is required.");
        return strategies.get(category);
    }
}
