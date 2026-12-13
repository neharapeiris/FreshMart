package com.freshmart.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Immutable product details and quantity captured for an order line. */
public record K2703107OrderItem(
        String productId,
        String productName,
        K2703107ProductCategory category,
        BigDecimal unitPrice,
        int quantity) {

    public K2703107OrderItem {
        productId = requireText(productId, "Product ID");
        productName = requireText(productName, "Product name");
        category = Objects.requireNonNull(category, "Product category is required.");
        unitPrice = Objects.requireNonNull(unitPrice, "Unit price is required.");
        try {
            unitPrice = unitPrice.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(
                    "Unit price must not have more than two decimal places.", exception);
        }
        if (unitPrice.signum() <= 0) {
            throw new IllegalArgumentException("Unit price must be greater than zero.");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("Order item quantity must be positive.");
        }
    }

    public K2703107OrderItem(K2703107Product product, int quantity) {
        this(Objects.requireNonNull(product, "Product is required.").productId(),
                product.productName(), product.category(), product.unitPrice(), quantity);
    }

    private static String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return value.trim();
    }
}
