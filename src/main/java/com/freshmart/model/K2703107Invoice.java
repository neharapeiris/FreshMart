package com.freshmart.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Immutable invoice and customer/product snapshots for one successfully placed order. */
public record K2703107Invoice(
        long invoiceId,
        String invoiceNumber,
        LocalDateTime invoiceDate,
        long orderId,
        long customerId,
        String customerNic,
        String customerName,
        String customerContact,
        String deliveryAddress,
        String customerEmail,
        List<K2703107InvoiceItem> items,
        List<K2703107InvoiceCategoryAmount> categoryAmounts,
        BigDecimal productTotal,
        BigDecimal discountAmount,
        BigDecimal deliveryFee,
        BigDecimal taxAmount,
        BigDecimal minimumOrderValue,
        BigDecimal finalAmount) {

    public K2703107Invoice {
        if (invoiceId < 0 || orderId <= 0 || customerId <= 0) {
            throw new IllegalArgumentException("Invoice, order, and customer IDs are invalid.");
        }
        if (invoiceNumber == null || invoiceNumber.isBlank()) {
            throw new IllegalArgumentException("Invoice number is required.");
        }
        Objects.requireNonNull(invoiceDate, "Invoice date is required.");
        requireText(customerNic, "Customer NIC");
        requireText(customerName, "Customer name");
        requireText(customerContact, "Customer contact");
        requireText(deliveryAddress, "Delivery address");
        requireText(customerEmail, "Customer email");
        items = List.copyOf(items);
        categoryAmounts = List.copyOf(categoryAmounts);
        if (items.isEmpty()) throw new IllegalArgumentException("Invoice needs at least one item.");
        Objects.requireNonNull(productTotal, "Product total is required.");
        Objects.requireNonNull(discountAmount, "Discount is required.");
        Objects.requireNonNull(deliveryFee, "Delivery fee is required.");
        Objects.requireNonNull(taxAmount, "Tax amount is required.");
        Objects.requireNonNull(minimumOrderValue, "Minimum order value is required.");
        Objects.requireNonNull(finalAmount, "Final amount is required.");
        if (productTotal.signum() <= 0 || discountAmount.signum() < 0
                || deliveryFee.signum() < 0 || taxAmount.signum() < 0
                || finalAmount.signum() <= 0) {
            throw new IllegalArgumentException("Invoice totals contain invalid amounts.");
        }
    }

    private static void requireText(String value, String label) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(label + " is required.");
    }
}
