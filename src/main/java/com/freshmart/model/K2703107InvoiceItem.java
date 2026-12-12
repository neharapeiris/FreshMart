package com.freshmart.model;

import java.math.BigDecimal;
import java.util.Objects;

/** Historical product snapshot stored on an invoice. */
public record K2703107InvoiceItem(
        String productId,
        String productName,
        K2703107ProductCategory category,
        BigDecimal unitPrice,
        int quantity,
        BigDecimal productSubtotal) {

    public K2703107InvoiceItem {
        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("Invoice item product ID is required.");
        }
        if (productName == null || productName.isBlank()) {
            throw new IllegalArgumentException("Invoice item product name is required.");
        }
        Objects.requireNonNull(category, "Invoice item category is required.");
        Objects.requireNonNull(unitPrice, "Invoice item unit price is required.");
        Objects.requireNonNull(productSubtotal, "Invoice item subtotal is required.");
        if (quantity <= 0 || unitPrice.signum() <= 0 || productSubtotal.signum() <= 0) {
            throw new IllegalArgumentException("Invoice item amounts and quantity must be positive.");
        }
        productId = productId.trim();
        productName = productName.trim();
    }

    public static K2703107InvoiceItem from(K2703107OrderItem item) {
        return new K2703107InvoiceItem(item.productId(), item.productName(), item.category(),
                item.unitPrice(), item.quantity(), item.unitPrice()
                .multiply(BigDecimal.valueOf(item.quantity())).setScale(2, java.math.RoundingMode.HALF_UP));
    }
}
