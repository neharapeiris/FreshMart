package com.freshmart.service;

import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.repository.K2703107ProductRepository;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/** Customer-facing catalogue queries and the product availability check. */
public final class K2703107ProductCatalogue {
    private final K2703107ProductRepository productRepository;

    public K2703107ProductCatalogue(K2703107ProductRepository productRepository) {
        this.productRepository = Objects.requireNonNull(
                productRepository, "Product repository is required.");
    }

    /** Lists all catalogue products so out-of-stock items can still be shown clearly. */
    public List<K2703107Product> browseAllProducts() throws SQLException {
        return productRepository.findAll();
    }

    /** Lists only products that currently meet the order availability rule. */
    public List<K2703107Product> browseAvailableProducts() throws SQLException {
        return browseAllProducts().stream()
                .filter(K2703107Product::isAvailableForOrder)
                .toList();
    }

    /** Category browsing includes out-of-stock products, whose status remains visible. */
    public List<K2703107Product> browseByCategory(K2703107ProductCategory category)
            throws SQLException {
        return productRepository.findByCategory(category);
    }

    public List<K2703107Product> searchByName(String query) throws SQLException {
        return productRepository.searchByName(query);
    }

    public List<K2703107Product> searchByProductId(String query) throws SQLException {
        return productRepository.searchById(query);
    }

    /** Searches product names and IDs with a case-insensitive partial match. */
    public List<K2703107Product> search(String query) throws SQLException {
        return productRepository.search(query);
    }

    /**
     * Checks a product's stock before a future order builder accepts it.
     * This checks eligibility only; it does not create or reserve an order.
     */
    public K2703107Product requireAvailableForOrder(String productId) throws SQLException {
        K2703107Product product = productRepository.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Product was not found."));
        if (!product.isAvailableForOrder()) {
            throw new IllegalStateException("Product is not currently available for ordering.");
        }
        return product;
    }
}
