package com.freshmart.service;

import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderItem;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.strategy.K2703107PricingBreakdown;
import com.freshmart.strategy.K2703107PricingContext;
import com.freshmart.strategy.K2703107PricingStrategy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** Calculates category-based pricing components for an order without generating an invoice. */
public final class K2703107PricingService {
    private static final BigDecimal DISCOUNT_THRESHOLD = new BigDecimal("10000.00");
    private static final int MONEY_SCALE = 2;
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

    private final K2703107PricingContext pricingContext;

    public K2703107PricingService() {
        this(new K2703107PricingContext());
    }

    public K2703107PricingService(K2703107PricingContext pricingContext) {
        this.pricingContext = Objects.requireNonNull(
                pricingContext, "Pricing context is required.");
    }

    /**
     * Uses one order-level minimum and delivery fee, while keeping discount and tax
     * calculations separate by category. Monetary components are rounded to cents.
     */
    public K2703107PricingBreakdown calculate(K2703107Order order) {
        Objects.requireNonNull(order, "Order is required.");

        Map<K2703107ProductCategory, BigDecimal> subtotals =
                new EnumMap<>(K2703107ProductCategory.class);
        for (K2703107OrderItem item : order.items()) {
            BigDecimal lineTotal = item.unitPrice().multiply(BigDecimal.valueOf(item.quantity()));
            subtotals.merge(item.category(), lineTotal, BigDecimal::add);
        }
        if (subtotals.isEmpty()) {
            throw new IllegalArgumentException("An order must contain at least one product.");
        }
        subtotals.replaceAll((category, amount) -> money(amount));

        BigDecimal productTotal = money(subtotals.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal minimumOrderValue = BigDecimal.ZERO;
        BigDecimal deliveryFee = BigDecimal.ZERO;
        for (K2703107ProductCategory category : subtotals.keySet()) {
            K2703107PricingStrategy strategy = pricingContext.strategyFor(category);
            minimumOrderValue = minimumOrderValue.max(strategy.minimumOrderValue());
            deliveryFee = deliveryFee.max(strategy.deliveryFee());
        }
        minimumOrderValue = money(minimumOrderValue);
        deliveryFee = money(deliveryFee);
        if (productTotal.compareTo(minimumOrderValue) < 0) {
            throw new IllegalArgumentException("Order product total must be at least LKR "
                    + minimumOrderValue.toPlainString() + ".");
        }

        boolean discountEligible = productTotal.compareTo(DISCOUNT_THRESHOLD) > 0;
        Map<K2703107ProductCategory, BigDecimal> discounts =
                new EnumMap<>(K2703107ProductCategory.class);
        Map<K2703107ProductCategory, BigDecimal> taxes =
                new EnumMap<>(K2703107ProductCategory.class);
        for (Map.Entry<K2703107ProductCategory, BigDecimal> entry : subtotals.entrySet()) {
            K2703107PricingStrategy strategy = pricingContext.strategyFor(entry.getKey());
            BigDecimal discount = discountEligible
                    ? money(entry.getValue().multiply(strategy.discountRate()))
                    : money(BigDecimal.ZERO);
            BigDecimal taxableSubtotal = entry.getValue().subtract(discount);
            BigDecimal tax = money(taxableSubtotal.multiply(strategy.taxRate()));
            discounts.put(entry.getKey(), discount);
            taxes.put(entry.getKey(), tax);
        }

        BigDecimal discountTotal = money(discounts.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal taxTotal = money(taxes.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        return new K2703107PricingBreakdown(
                subtotals, productTotal, discounts, discountTotal, deliveryFee,
                taxes, taxTotal, minimumOrderValue);
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(MONEY_SCALE, ROUNDING_MODE);
    }
}
