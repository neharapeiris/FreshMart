package com.freshmart.model;

import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.service.K2703107ProductCatalogue;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Step-by-step order construction with customer, stock, and delivery validation. */
public final class K2703107OrderBuilder {
    private final K2703107CustomerRepository customerRepository;
    private final K2703107ProductCatalogue productCatalogue;
    private final Clock clock;
    private final List<K2703107OrderItem> selectedItems = new ArrayList<>();

    private K2703107Customer customer;
    private LocalDate deliveryDate;
    private String deliveryTimeSlot;

    public K2703107OrderBuilder(
            K2703107CustomerRepository customerRepository,
            K2703107ProductCatalogue productCatalogue) {
        this(customerRepository, productCatalogue, Clock.systemDefaultZone());
    }

    /** Clock injection makes the same-day rule deterministic in tests. */
    public K2703107OrderBuilder(
            K2703107CustomerRepository customerRepository,
            K2703107ProductCatalogue productCatalogue,
            Clock clock) {
        this.customerRepository = Objects.requireNonNull(
                customerRepository, "Customer repository is required.");
        this.productCatalogue = Objects.requireNonNull(
                productCatalogue, "Product catalogue is required.");
        this.clock = Objects.requireNonNull(clock, "Clock is required.");
    }

    public K2703107OrderBuilder customer(K2703107Customer customer) {
        this.customer = customer;
        return this;
    }

    public K2703107OrderBuilder addProduct(K2703107Product product, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Order item quantity must be positive.");
        }
        selectedItems.add(new K2703107OrderItem(product, quantity));
        return this;
    }

    public K2703107OrderBuilder deliveryDate(LocalDate deliveryDate) {
        this.deliveryDate = deliveryDate;
        return this;
    }

    public K2703107OrderBuilder deliveryTimeSlot(String deliveryTimeSlot) {
        this.deliveryTimeSlot = deliveryTimeSlot == null ? null : deliveryTimeSlot.trim();
        return this;
    }

    public K2703107Order build() throws SQLException {
        K2703107Customer persistedCustomer = resolveCustomer();
        if (selectedItems.isEmpty()) {
            throw new IllegalStateException("An order must contain at least one product.");
        }
        if (deliveryDate == null) {
            throw new IllegalStateException("Delivery date is required.");
        }
        if (deliveryDate.equals(LocalDate.now(clock))) {
            throw new IllegalArgumentException("Same-day delivery is not allowed.");
        }
        if (deliveryTimeSlot == null || deliveryTimeSlot.isBlank()) {
            throw new IllegalStateException("Delivery time slot is required.");
        }

        List<K2703107OrderItem> verifiedItems = new ArrayList<>();
        for (K2703107OrderItem selectedItem : selectedItems) {
            K2703107Product currentProduct = productCatalogue.requireAvailableForOrder(
                    selectedItem.productId());
            verifiedItems.add(new K2703107OrderItem(currentProduct, selectedItem.quantity()));
        }

        return new K2703107Order(
                persistedCustomer,
                verifiedItems,
                deliveryDate,
                deliveryTimeSlot,
                K2703107OrderStatus.PLACED);
    }

    private K2703107Customer resolveCustomer() throws SQLException {
        if (customer == null || !customer.isRegistered()) {
            throw new IllegalArgumentException("A registered customer is required.");
        }
        return customerRepository.findById(customer.customerId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "The selected customer does not exist."));
    }
}
