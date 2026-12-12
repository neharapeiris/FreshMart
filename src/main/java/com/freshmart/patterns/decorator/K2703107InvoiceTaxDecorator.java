package com.freshmart.patterns.decorator;

import com.freshmart.strategy.K2703107PricingBreakdown;

import java.util.Objects;

/** Adds Strategy-calculated tax after category discounts. */
public final class K2703107InvoiceTaxDecorator extends K2703107InvoiceAmountDecorator {
    private final java.math.BigDecimal tax;

    public K2703107InvoiceTaxDecorator(
            K2703107InvoiceCalculation calculation, K2703107PricingBreakdown pricing) {
        super(calculation);
        this.tax = Objects.requireNonNull(pricing, "Pricing is required.").taxTotal();
    }

    @Override
    public java.math.BigDecimal amountPayable() {
        return calculation.amountPayable().add(tax).setScale(2, java.math.RoundingMode.HALF_UP);
    }
}
