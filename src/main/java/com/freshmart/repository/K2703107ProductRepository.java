package com.freshmart.repository;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** SQLite persistence operations for FreshMart products. */
public final class K2703107ProductRepository implements AutoCloseable {
    private final Connection connection;

    /** Opens a connection using the project's existing database configuration. */
    public K2703107ProductRepository() throws SQLException {
        this(K2703107DatabaseConfig.getConnection());
    }

    /** Uses and owns the supplied connection; close this repository when finished. */
    public K2703107ProductRepository(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "Connection is required.");
    }

    public void addProduct(K2703107Product product) throws SQLException {
        Objects.requireNonNull(product, "Product is required.");
        String sql = """
                INSERT INTO products
                    (product_id, product_name, category, unit_price, stock_quantity, stock_status)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindProduct(statement, product);
            statement.executeUpdate();
        }
    }

    /** Updates all mutable product fields. Returns false when the ID is not found. */
    public boolean updateProduct(K2703107Product product) throws SQLException {
        Objects.requireNonNull(product, "Product is required.");
        String sql = """
                UPDATE products
                SET product_name = ?, category = ?, unit_price = ?,
                    stock_quantity = ?, stock_status = ?
                WHERE product_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, product.productName());
            statement.setString(2, product.category().name());
            statement.setString(3, product.unitPrice().toPlainString());
            statement.setInt(4, product.stockQuantity());
            statement.setString(5, product.stockStatus().name());
            statement.setString(6, product.productId());
            return statement.executeUpdate() > 0;
        }
    }

    /** Removes a product by ID. Returns false when the ID is not found. */
    public boolean removeProduct(String productId) throws SQLException {
        String sql = "DELETE FROM products WHERE product_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, requireId(productId));
            return statement.executeUpdate() > 0;
        }
    }

    public Optional<K2703107Product> findById(String productId) throws SQLException {
        String sql = "SELECT * FROM products WHERE product_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, requireId(productId));
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapProduct(resultSet)) : Optional.empty();
            }
        }
    }

    /** Returns the complete catalogue, including products currently out of stock. */
    public List<K2703107Product> findAll() throws SQLException {
        String sql = """
                SELECT * FROM products
                ORDER BY product_name COLLATE NOCASE, product_id
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            return readProducts(statement);
        }
    }

    /** Searches product names with a case-insensitive partial match. */
    public List<K2703107Product> searchByName(String query) throws SQLException {
        return searchByColumn(query, "product_name");
    }

    /** Searches product IDs with a case-insensitive partial match. */
    public List<K2703107Product> searchById(String query) throws SQLException {
        return searchByColumn(query, "product_id");
    }

    /** Searches product names and IDs with a case-insensitive partial match. */
    public List<K2703107Product> search(String query) throws SQLException {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String sql = """
                SELECT * FROM products
                WHERE product_name LIKE ? COLLATE NOCASE
                   OR product_id LIKE ? COLLATE NOCASE
                ORDER BY product_name COLLATE NOCASE, product_id
                """;
        String pattern = "%" + query.trim() + "%";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pattern);
            statement.setString(2, pattern);
            return readProducts(statement);
        }
    }

    public List<K2703107Product> findByCategory(K2703107ProductCategory category)
            throws SQLException {
        Objects.requireNonNull(category, "Category is required.");
        String sql = """
                SELECT * FROM products
                WHERE category = ?
                ORDER BY product_name COLLATE NOCASE, product_id
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, category.name());
            return readProducts(statement);
        }
    }

    /** Updates quantity and status as explicitly supplied; no low-stock threshold is assumed. */
    public boolean updateStock(String productId, int quantity, K2703107StockStatus status)
            throws SQLException {
        String id = requireId(productId);
        if (quantity < 0) {
            throw new IllegalArgumentException("Stock quantity cannot be negative.");
        }
        Objects.requireNonNull(status, "Stock status is required.");
        String sql = """
                UPDATE products
                SET stock_quantity = ?, stock_status = ?
                WHERE product_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, quantity);
            statement.setString(2, status.name());
            statement.setString(3, id);
            return statement.executeUpdate() > 0;
        }
    }

    /**
     * Atomically deducts order quantity only while the product remains In Stock
     * and has enough units. Returns false if those conditions are no longer true.
     */
    public boolean deductAvailableStock(String productId, int quantity) throws SQLException {
        String id = requireId(productId);
        if (quantity <= 0) {
            throw new IllegalArgumentException("Deduction quantity must be positive.");
        }
        String sql = """
                UPDATE products
                SET stock_quantity = stock_quantity - ?,
                    stock_status = CASE
                        WHEN stock_quantity - ? = 0 THEN 'OUT_OF_STOCK'
                        ELSE stock_status
                    END
                WHERE product_id = ?
                  AND stock_status = 'IN_STOCK'
                  AND stock_quantity >= ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, quantity);
            statement.setInt(2, quantity);
            statement.setString(3, id);
            statement.setInt(4, quantity);
            return statement.executeUpdate() == 1;
        }
    }

    /**
     * Restores reserved order stock inside the caller's transaction. A previously
     * out-of-stock product becomes in-stock once its quantity is positive; other
     * existing statuses are preserved because FreshMart defines no low-stock threshold.
     */
    public boolean restoreStock(String productId, int quantity) throws SQLException {
        String id = requireId(productId);
        if (quantity <= 0) {
            throw new IllegalArgumentException("Restoration quantity must be positive.");
        }
        String sql = """
                UPDATE products
                SET stock_quantity = stock_quantity + ?,
                    stock_status = CASE
                        WHEN stock_status = 'OUT_OF_STOCK' THEN 'IN_STOCK'
                        ELSE stock_status
                    END
                WHERE product_id = ?
                  AND stock_quantity <= 2147483647 - ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, quantity);
            statement.setString(2, id);
            statement.setInt(3, quantity);
            return statement.executeUpdate() == 1;
        }
    }

    private List<K2703107Product> readProducts(PreparedStatement statement) throws SQLException {
        List<K2703107Product> products = new ArrayList<>();
        try (ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                products.add(mapProduct(resultSet));
            }
        }
        return products;
    }

    private List<K2703107Product> searchByColumn(String query, String column) throws SQLException {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        // The only callers pass fixed column names; user input is always a bound parameter.
        String sql = "SELECT * FROM products WHERE " + column
                + " LIKE ? COLLATE NOCASE ORDER BY product_name COLLATE NOCASE, product_id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, "%" + query.trim() + "%");
            return readProducts(statement);
        }
    }

    private static void bindProduct(PreparedStatement statement, K2703107Product product)
            throws SQLException {
        statement.setString(1, product.productId());
        statement.setString(2, product.productName());
        statement.setString(3, product.category().name());
        statement.setString(4, product.unitPrice().toPlainString());
        statement.setInt(5, product.stockQuantity());
        statement.setString(6, product.stockStatus().name());
    }

    private static K2703107Product mapProduct(ResultSet resultSet) throws SQLException {
        return new K2703107Product(
                resultSet.getString("product_id"),
                resultSet.getString("product_name"),
                K2703107ProductCategory.valueOf(resultSet.getString("category")),
                new BigDecimal(resultSet.getString("unit_price")),
                resultSet.getInt("stock_quantity"),
                K2703107StockStatus.valueOf(resultSet.getString("stock_status")));
    }

    private static String requireId(String productId) {
        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("Product ID is required.");
        }
        return productId.trim();
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
