package com.freshmart.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

public record K2703107Product(
        String productId,
        String productName,
        K2703107ProductCategory category,
        BigDecimal unitPrice,
        int stockQuantity,
        K2703107StockStatus stockStatus) {

    public K2703107Product {
        productId = requireText(productId, "Product ID");
        productName = requireText(productName, "Product name");
        category = Objects.requireNonNull(category, "Category is required.");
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
        if (stockQuantity < 0) {
            throw new IllegalArgumentException("Stock quantity cannot be negative.");
        }
        stockStatus = Objects.requireNonNull(stockStatus, "Stock status is required.");
    }

    /** A product is orderable only when its status and quantity both indicate stock. */
    public boolean isAvailableForOrder() {
        return stockStatus == K2703107StockStatus.IN_STOCK && stockQuantity > 0;
    }

    private static String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return value.trim();
    }
}
