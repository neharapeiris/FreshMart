package com.freshmart.patterns.decorator;

import com.freshmart.strategy.K2703107PricingBreakdown;

import java.math.BigDecimal;
import java.util.Objects;

/** Base invoice value is the product subtotal supplied by the Strategy service. */
public final class K2703107BaseInvoiceCalculation implements K2703107InvoiceCalculation {
    private final BigDecimal productTotal;

    public K2703107BaseInvoiceCalculation(K2703107PricingBreakdown pricing) {
        this.productTotal = Objects.requireNonNull(pricing, "Pricing is required.").productTotal();
    }

    @Override
    public BigDecimal amountPayable() {
        return productTotal;
    }
}
