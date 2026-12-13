package com.freshmart.service;

import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderItem;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.strategy.K2703107DairyPricingStrategy;
import com.freshmart.strategy.K2703107FruitsPricingStrategy;
import com.freshmart.strategy.K2703107HouseholdEssentialsPricingStrategy;
import com.freshmart.strategy.K2703107PricingBreakdown;
import com.freshmart.strategy.K2703107PricingStrategy;
import com.freshmart.strategy.K2703107VegetablesPricingStrategy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class K2703107PricingServiceTest {
    private final K2703107PricingService pricingService = new K2703107PricingService();

    @Test
    void categoryStrategiesProvideTheCourseworkRates() {
        assertStrategy(new K2703107VegetablesPricingStrategy(), K2703107ProductCategory.VEGETABLES,
                "300", "2000", "0.05", "0.05");
        assertStrategy(new K2703107FruitsPricingStrategy(), K2703107ProductCategory.FRUITS,
                "350", "2500", "0.05", "0.05");
        assertStrategy(new K2703107DairyPricingStrategy(), K2703107ProductCategory.DAIRY,
                "400", "3000", "0.08", "0.08");
        assertStrategy(new K2703107HouseholdEssentialsPricingStrategy(),
                K2703107ProductCategory.HOUSEHOLD_ESSENTIALS,
                "500", "4000", "0.10", "0.10");
    }

    @Test
    void appliesCategoryDiscountWhenProductTotalExceedsTenThousand() {
        K2703107PricingBreakdown result = pricingService.calculate(order(item(
                "P-1", "Veg", K2703107ProductCategory.VEGETABLES, "10000.01", 1)));

        assertMoney("10000.01", result.productTotal());
        assertMoney("500.00", result.discountTotal());
        assertMoney("475.00", result.taxTotal());
    }

    @Test
    void doesNotDiscountOrderExactlyAtTenThousand() {
        K2703107PricingBreakdown result = pricingService.calculate(order(item(
                "P-1", "Veg", K2703107ProductCategory.VEGETABLES, "10000", 1)));

        assertMoney("0.00", result.discountTotal());
        assertMoney("500.00", result.taxTotal());
    }

    @Test
    void doesNotDiscountOrderBelowTenThousand() {
        K2703107PricingBreakdown result = pricingService.calculate(order(item(
                "P-1", "Veg", K2703107ProductCategory.VEGETABLES, "9999.99", 1)));

        assertMoney("0.00", result.discountTotal());
        assertMoney("500.00", result.taxTotal());
    }

    @Test
    void usesCategorySpecificDiscountAndTaxForMixedBasket() {
        K2703107PricingBreakdown result = pricingService.calculate(order(
                item("P-V", "Veg", K2703107ProductCategory.VEGETABLES, "2500", 2),
                item("P-D", "Milk", K2703107ProductCategory.DAIRY, "6000", 1)));

        assertMoney("11000.00", result.productTotal());
        assertMoney("5000.00", result.productTotalsByCategory()
                .get(K2703107ProductCategory.VEGETABLES));
        assertMoney("6000.00", result.productTotalsByCategory()
                .get(K2703107ProductCategory.DAIRY));
        assertMoney("250.00", result.discountsByCategory()
                .get(K2703107ProductCategory.VEGETABLES));
        assertMoney("480.00", result.discountsByCategory()
                .get(K2703107ProductCategory.DAIRY));
        assertMoney("730.00", result.discountTotal());
        assertMoney("237.50", result.taxesByCategory()
                .get(K2703107ProductCategory.VEGETABLES));
        assertMoney("441.60", result.taxesByCategory()
                .get(K2703107ProductCategory.DAIRY));
        assertMoney("679.10", result.taxTotal());
        assertMoney("400.00", result.deliveryFee());
        assertMoney("3000.00", result.minimumOrderValue());
    }

    @Test
    void rejectsProductTotalBelowApplicableMinimum() {
        assertThrows(IllegalArgumentException.class, () -> pricingService.calculate(order(item(
                "P-H", "Soap", K2703107ProductCategory.HOUSEHOLD_ESSENTIALS, "3999.99", 1))));
    }

    @Test
    void roundsMonetaryValuesToTwoPlacesUsingHalfUp() {
        K2703107PricingBreakdown result = pricingService.calculate(order(item(
                "P-V", "Veg", K2703107ProductCategory.VEGETABLES, "3333.33", 1)));

        assertMoney("3333.33", result.productTotalsByCategory()
                .get(K2703107ProductCategory.VEGETABLES));
        assertMoney("166.67", result.taxesByCategory()
                .get(K2703107ProductCategory.VEGETABLES));
        assertEquals(2, result.productTotal().scale());
        assertEquals(2, result.discountTotal().scale());
        assertEquals(2, result.deliveryFee().scale());
        assertEquals(2, result.taxTotal().scale());
    }

    @Test
    void roundsExactHalfCentTaxUpward() {
        K2703107PricingBreakdown result = pricingService.calculate(order(item(
                "P-V", "Veg", K2703107ProductCategory.VEGETABLES, "2000.10", 1)));

        assertMoney("100.01", result.taxTotal());
    }

    private static void assertStrategy(
            K2703107PricingStrategy strategy,
            K2703107ProductCategory category,
            String fee,
            String minimum,
            String discount,
            String tax) {
        assertEquals(category, strategy.category());
        assertMoney(fee, strategy.deliveryFee());
        assertMoney(minimum, strategy.minimumOrderValue());
        assertEquals(0, new BigDecimal(discount).compareTo(strategy.discountRate()));
        assertEquals(0, new BigDecimal(tax).compareTo(strategy.taxRate()));
    }

    private static K2703107Order order(K2703107OrderItem... items) {
        return K2703107Order.restoreFromPersistence(
                1,
                new K2703107Customer(1, "NIC-1", "Test Customer", "0771234567",
                        "1 Test Road", "test@example.com"),
                List.of(items),
                LocalDate.of(2026, 12, 14),
                "09:00-12:00",
                K2703107OrderStatus.PLACED);
    }

    private static K2703107OrderItem item(
            String id, String name, K2703107ProductCategory category, String unitPrice, int quantity) {
        return new K2703107OrderItem(
                id, name, category, new BigDecimal(unitPrice), quantity);
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "Expected LKR " + expected + " but got " + actual);
    }
}
