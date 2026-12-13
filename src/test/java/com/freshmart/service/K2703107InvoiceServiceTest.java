package com.freshmart.service;

import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107Invoice;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderItem;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107ProductCategory;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class K2703107InvoiceServiceTest {
    private final K2703107InvoiceService service = new K2703107InvoiceService();

    @Test
    void appliesCategoryDiscountTaxDeliveryAndDecoratorTotalForMixedOrder() {
        K2703107Order order = order(
                item("VEG-1", K2703107ProductCategory.VEGETABLES, "6000.00", 1),
                item("DAIRY-1", K2703107ProductCategory.DAIRY, "5000.00", 1));

        K2703107Invoice invoice = service.generate(order);

        assertMoney("11000.00", invoice.productTotal());
        assertMoney("700.00", invoice.discountAmount());
        assertMoney("400.00", invoice.deliveryFee());
        assertMoney("653.00", invoice.taxAmount());
        assertMoney("11353.00", invoice.finalAmount());
        assertMoney("300.00", invoice.categoryAmounts().get(0).discountAmount());
        assertMoney("400.00", invoice.categoryAmounts().get(1).discountAmount());
        assertEquals(2, invoice.items().size());
        assertEquals("FM-INV-42", invoice.invoiceNumber());
    }

    @Test
    void doesNotApplyDiscountAtExactlyTenThousand() {
        K2703107Order order = order(
                item("VEG-2", K2703107ProductCategory.VEGETABLES, "6000.00", 1),
                item("DAIRY-2", K2703107ProductCategory.DAIRY, "4000.00", 1));

        K2703107Invoice invoice = service.generate(order);

        assertMoney("10000.00", invoice.productTotal());
        assertMoney("0.00", invoice.discountAmount());
        assertMoney("620.00", invoice.taxAmount());
        assertMoney("11020.00", invoice.finalAmount());
    }

    @Test
    void doesNotApplyDiscountBelowTenThousand() {
        K2703107Invoice invoice = service.generate(order(
                item("VEG-3", K2703107ProductCategory.VEGETABLES, "3000.00", 1),
                item("FRUIT-3", K2703107ProductCategory.FRUITS, "2500.00", 1)));

        assertMoney("5500.00", invoice.productTotal());
        assertMoney("0.00", invoice.discountAmount());
        assertMoney("275.00", invoice.taxAmount());
        assertMoney("6125.00", invoice.finalAmount());
    }

    @Test
    void invoiceLineTotalsExactlyReconcileWithProductTotal() {
        K2703107Invoice invoice = service.generate(order(
                item("VEG-CENTS-1", K2703107ProductCategory.VEGETABLES, "2000.01", 1),
                item("VEG-CENTS-2", K2703107ProductCategory.VEGETABLES, "2000.02", 3)));

        BigDecimal linesTotal = invoice.items().stream()
                .map(com.freshmart.model.K2703107InvoiceItem::productSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertMoney("8000.07", linesTotal);
        assertMoney("8000.07", invoice.productTotal());
        assertMoney("0.00", invoice.discountAmount());
        assertMoney("300.00", invoice.deliveryFee());
        assertMoney("400.00", invoice.taxAmount());
        assertMoney("8700.07", invoice.finalAmount());
    }

    @Test
    void rejectsTheReportedSubCentReproductionBeforeInvoiceCalculation() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> item("SUBCENT", K2703107ProductCategory.VEGETABLES, "2000.005", 1));
    }

    private static K2703107Order order(K2703107OrderItem... items) {
        return K2703107Order.restoreFromPersistence(42, new K2703107Customer(
                        7, "NIC-42", "Invoice Customer", "0771234567", "Main Street", "invoice@example.com"),
                List.of(items), LocalDate.of(2026, 12, 20), "Morning",
                K2703107OrderStatus.PLACED, LocalDateTime.of(2026, 12, 12, 10, 0));
    }

    private static K2703107OrderItem item(
            String id, K2703107ProductCategory category, String price, int quantity) {
        return new K2703107OrderItem(id, id + " name", category, new BigDecimal(price), quantity);
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "Expected LKR " + expected + " but got LKR " + actual);
    }
}
