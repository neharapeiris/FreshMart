package com.freshmart.service;

import com.freshmart.model.K2703107Invoice;
import com.freshmart.model.K2703107InvoiceCategoryAmount;
import com.freshmart.model.K2703107InvoiceItem;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.patterns.decorator.K2703107BaseInvoiceCalculation;
import com.freshmart.patterns.decorator.K2703107InvoiceCalculation;
import com.freshmart.patterns.decorator.K2703107InvoiceDeliveryFeeDecorator;
import com.freshmart.patterns.decorator.K2703107InvoiceDiscountDecorator;
import com.freshmart.patterns.decorator.K2703107InvoiceTaxDecorator;
import com.freshmart.strategy.K2703107PricingBreakdown;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Builds invoice snapshots using Strategy results and Decorator amount layers. */
public final class K2703107InvoiceService {
    private final K2703107PricingService pricingService;

    public K2703107InvoiceService() {
        this(new K2703107PricingService());
    }

    public K2703107InvoiceService(K2703107PricingService pricingService) {
        this.pricingService = Objects.requireNonNull(pricingService, "Pricing service is required.");
    }

    public K2703107Invoice generate(K2703107Order order) {
        Objects.requireNonNull(order, "Order is required.");
        if (!order.isPersisted()) {
            throw new IllegalArgumentException("An invoice can only be generated for a saved order.");
        }
        K2703107PricingBreakdown pricing = pricingService.calculate(order);
        K2703107InvoiceCalculation calculation = new K2703107BaseInvoiceCalculation(pricing);
        calculation = new K2703107InvoiceDiscountDecorator(calculation, pricing);
        calculation = new K2703107InvoiceDeliveryFeeDecorator(calculation, pricing);
        calculation = new K2703107InvoiceTaxDecorator(calculation, pricing);

        List<K2703107InvoiceItem> items = order.items().stream()
                .map(K2703107InvoiceItem::from).toList();
        BigDecimal lineTotal = items.stream()
                .map(K2703107InvoiceItem::productSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (lineTotal.compareTo(pricing.productTotal()) != 0) {
            throw new IllegalStateException(
                    "Invoice line totals do not match the calculated product total.");
        }
        List<K2703107InvoiceCategoryAmount> categoryAmounts = new ArrayList<>();
        for (K2703107ProductCategory category : pricing.productTotalsByCategory().keySet()) {
            categoryAmounts.add(new K2703107InvoiceCategoryAmount(
                    category,
                    pricing.productTotalsByCategory().get(category),
                    pricing.discountsByCategory().get(category),
                    pricing.taxesByCategory().get(category)));
        }
        var customer = order.customer();
        BigDecimal finalAmount = calculation.amountPayable().setScale(2, RoundingMode.HALF_UP);
        return new K2703107Invoice(
                0,
                "FM-INV-" + order.orderId(),
                LocalDateTime.now(),
                order.orderId(),
                customer.customerId(),
                customer.nic(),
                customer.fullName(),
                customer.contactNumber(),
                customer.deliveryAddress(),
                customer.email(),
                items,
                categoryAmounts,
                pricing.productTotal(),
                pricing.discountTotal(),
                pricing.deliveryFee(),
                pricing.taxTotal(),
                pricing.minimumOrderValue(),
                finalAmount);
    }
}
