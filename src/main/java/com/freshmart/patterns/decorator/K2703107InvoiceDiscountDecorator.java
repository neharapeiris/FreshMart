package com.freshmart.patterns.decorator;

import com.freshmart.strategy.K2703107PricingBreakdown;

import java.math.BigDecimal;
import java.util.Objects;

/** Subtracts the Strategy-calculated category discounts from the invoice value. */
public final class K2703107InvoiceDiscountDecorator extends K2703107InvoiceAmountDecorator {
    private final BigDecimal discount;

    public K2703107InvoiceDiscountDecorator(
            K2703107InvoiceCalculation calculation, K2703107PricingBreakdown pricing) {
        super(calculation);
        this.discount = Objects.requireNonNull(pricing, "Pricing is required.").discountTotal();
    }

    @Override
    public BigDecimal amountPayable() {
        return calculation.amountPayable().subtract(discount);
    }
}
