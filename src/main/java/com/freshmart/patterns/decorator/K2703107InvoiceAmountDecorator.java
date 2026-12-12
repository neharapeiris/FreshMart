package com.freshmart.patterns.decorator;

import java.util.Objects;

/** Shared wrapper for Decorator layers that adjust the invoice amount. */
public abstract class K2703107InvoiceAmountDecorator implements K2703107InvoiceCalculation {
    protected final K2703107InvoiceCalculation calculation;

    protected K2703107InvoiceAmountDecorator(K2703107InvoiceCalculation calculation) {
        this.calculation = Objects.requireNonNull(calculation, "Invoice calculation is required.");
    }
}
