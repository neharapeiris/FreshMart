package com.freshmart.service;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import com.freshmart.repository.K2703107ProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107ProductCatalogueTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107ProductRepository productRepository;
    private K2703107ProductCatalogue catalogue;

    @BeforeEach
    void setUp() throws SQLException {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        productRepository = new K2703107ProductRepository();
        catalogue = new K2703107ProductCatalogue(productRepository);
    }

    @AfterEach
    void tearDown() throws SQLException {
        try {
            if (productRepository != null) {
                productRepository.close();
            }
        } finally {
            if (originalUserDirectory == null) {
                System.clearProperty("user.dir");
            } else {
                System.setProperty("user.dir", originalUserDirectory);
            }
        }
    }

    @Test
    void browsesAllProductsAndSeparatesOrderableProducts() throws SQLException {
        productRepository.addProduct(product("V-101", "Carrot",
                K2703107ProductCategory.VEGETABLES, K2703107StockStatus.IN_STOCK, 8));
        productRepository.addProduct(product("D-102", "Milk",
                K2703107ProductCategory.DAIRY, K2703107StockStatus.OUT_OF_STOCK, 0));

        assertEquals(2, catalogue.browseAllProducts().size());
        assertEquals(List.of("V-101"), catalogue.browseAvailableProducts().stream()
                .map(K2703107Product::productId).toList());
        K2703107Product outOfStock = catalogue.browseAllProducts().stream()
                .filter(item -> item.productId().equals("D-102"))
                .findFirst().orElseThrow();
        assertEquals(K2703107StockStatus.OUT_OF_STOCK, outOfStock.stockStatus());
        assertEquals(0, outOfStock.stockQuantity());
    }

    @Test
    void browsesEachCourseworkCategory() throws SQLException {
        K2703107ProductCategory[] categories = K2703107ProductCategory.values();
        for (int index = 0; index < categories.length; index++) {
            productRepository.addProduct(product("P-" + index, "Product " + index,
                    categories[index], K2703107StockStatus.IN_STOCK, 4));
        }

        for (K2703107ProductCategory category : categories) {
            assertEquals(1, catalogue.browseByCategory(category).size());
            assertEquals(category, catalogue.browseByCategory(category).get(0).category());
        }
    }

    @Test
    void searchesByNameAndProductId() throws SQLException {
        productRepository.addProduct(product("VEG-201", "Red Apple",
                K2703107ProductCategory.FRUITS, K2703107StockStatus.IN_STOCK, 5));

        assertEquals("VEG-201", catalogue.searchByName("apple").get(0).productId());
        assertEquals("Red Apple", catalogue.searchByProductId("veg-20").get(0).productName());
    }

    @Test
    void emptyOrUnmatchedSearchReturnsNoProducts() throws SQLException {
        productRepository.addProduct(product("F-301", "Banana",
                K2703107ProductCategory.FRUITS, K2703107StockStatus.IN_STOCK, 5));

        assertTrue(catalogue.searchByName("").isEmpty());
        assertTrue(catalogue.searchByProductId("   ").isEmpty());
        assertTrue(catalogue.searchByName("not found").isEmpty());
        assertTrue(catalogue.searchByProductId("missing").isEmpty());
    }

    @Test
    void unavailableProductsCannotBeSelectedForAnOrder() throws SQLException {
        productRepository.addProduct(product("O-401", "Out item",
                K2703107ProductCategory.DAIRY, K2703107StockStatus.OUT_OF_STOCK, 0));
        productRepository.addProduct(product("L-402", "Low item",
                K2703107ProductCategory.VEGETABLES, K2703107StockStatus.LOW_STOCK, 3));
        productRepository.addProduct(product("Z-403", "Zero quantity item",
                K2703107ProductCategory.FRUITS, K2703107StockStatus.IN_STOCK, 0));
        productRepository.addProduct(product("I-404", "Available item",
                K2703107ProductCategory.HOUSEHOLD_ESSENTIALS,
                K2703107StockStatus.IN_STOCK, 2));

        assertThrows(IllegalStateException.class,
                () -> catalogue.requireAvailableForOrder("O-401"));
        assertThrows(IllegalStateException.class,
                () -> catalogue.requireAvailableForOrder("L-402"));
        assertThrows(IllegalStateException.class,
                () -> catalogue.requireAvailableForOrder("Z-403"));
        assertEquals("I-404", catalogue.requireAvailableForOrder("I-404").productId());
        assertThrows(IllegalArgumentException.class,
                () -> catalogue.requireAvailableForOrder("missing"));
    }

    private static K2703107Product product(
            String id,
            String name,
            K2703107ProductCategory category,
            K2703107StockStatus status,
            int quantity) {
        return new K2703107Product(id, name, category, new BigDecimal("100.00"), quantity, status);
    }
}
