package com.freshmart.patterns.decorator;

import com.freshmart.strategy.K2703107PricingBreakdown;

import java.util.Objects;

/** Adds the Strategy-calculated order delivery fee. */
public final class K2703107InvoiceDeliveryFeeDecorator extends K2703107InvoiceAmountDecorator {
    private final java.math.BigDecimal deliveryFee;

    public K2703107InvoiceDeliveryFeeDecorator(
            K2703107InvoiceCalculation calculation, K2703107PricingBreakdown pricing) {
        super(calculation);
        this.deliveryFee = Objects.requireNonNull(pricing, "Pricing is required.").deliveryFee();
    }

    @Override
    public java.math.BigDecimal amountPayable() {
        return calculation.amountPayable().add(deliveryFee);
    }
}
