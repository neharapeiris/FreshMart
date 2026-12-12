package com.freshmart.model;

import java.math.BigDecimal;
import java.util.Objects;

/** Category-level values calculated by the existing pricing Strategy service. */
public record K2703107InvoiceCategoryAmount(
        K2703107ProductCategory category,
        BigDecimal productTotal,
        BigDecimal discountAmount,
        BigDecimal taxAmount) {
    public K2703107InvoiceCategoryAmount {
        Objects.requireNonNull(category, "Invoice category is required.");
        Objects.requireNonNull(productTotal, "Category product total is required.");
        Objects.requireNonNull(discountAmount, "Category discount is required.");
        Objects.requireNonNull(taxAmount, "Category tax is required.");
    }
}
