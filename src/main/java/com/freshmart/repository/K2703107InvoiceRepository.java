package com.freshmart.repository;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107Invoice;
import com.freshmart.model.K2703107InvoiceCategoryAmount;
import com.freshmart.model.K2703107InvoiceItem;
import com.freshmart.model.K2703107ProductCategory;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** SQLite persistence for immutable invoice and line-item snapshots. */
public final class K2703107InvoiceRepository implements AutoCloseable {
    private final Connection connection;

    public K2703107InvoiceRepository() throws SQLException {
        this(K2703107DatabaseConfig.getConnection());
    }

    /** The caller owns the supplied connection and transaction. */
    public K2703107InvoiceRepository(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "Connection is required.");
    }

    public long save(K2703107Invoice invoice) throws SQLException {
        Objects.requireNonNull(invoice, "Invoice is required.");
        if (invoice.invoiceId() != 0) throw new IllegalArgumentException("Invoice is already saved.");
        if (connection.getAutoCommit()) {
            throw new SQLException("Saving an invoice requires an active transaction.");
        }
        long invoiceId = insertHeader(invoice);
        insertCustomerSnapshot(invoiceId, invoice);
        insertPricingSnapshot(invoiceId, invoice);
        insertItems(invoiceId, invoice.items());
        insertCategoryAmounts(invoiceId, invoice.categoryAmounts());
        return invoiceId;
    }

    public Optional<K2703107Invoice> findById(long invoiceId) throws SQLException {
        if (invoiceId <= 0) throw new IllegalArgumentException("Invoice ID must be positive.");
        String sql = """
                SELECT i.invoice_id, i.invoice_number, i.generated_at, i.order_id,
                       c.customer_id, c.nic, c.full_name, c.contact_number,
                       c.delivery_address, c.email,
                       p.product_total, p.discount_amount, p.delivery_fee, p.tax_amount,
                       p.minimum_order_value, p.final_amount
                FROM invoices i
                JOIN invoice_customer_details c ON c.invoice_id = i.invoice_id
                JOIN invoice_pricing_details p ON p.invoice_id = i.invoice_id
                WHERE i.invoice_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, invoiceId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return Optional.empty();
                return Optional.of(mapInvoice(result));
            }
        }
    }

    public Optional<K2703107Invoice> findByOrderId(long orderId) throws SQLException {
        if (orderId <= 0) throw new IllegalArgumentException("Order ID must be positive.");
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT invoice_id FROM invoices WHERE order_id = ?")) {
            statement.setLong(1, orderId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return Optional.empty();
                return findById(result.getLong("invoice_id"));
            }
        }
    }

    public List<K2703107Invoice> listByCustomerId(long customerId) throws SQLException {
        if (customerId <= 0) throw new IllegalArgumentException("Customer ID must be positive.");
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT i.invoice_id
                FROM invoices i
                JOIN invoice_customer_details c ON c.invoice_id = i.invoice_id
                WHERE c.customer_id = ?
                ORDER BY i.invoice_id DESC
                """)) {
            statement.setLong(1, customerId);
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) ids.add(results.getLong("invoice_id"));
            }
        }
        List<K2703107Invoice> invoices = new ArrayList<>();
        for (long id : ids) findById(id).ifPresent(invoices::add);
        return List.copyOf(invoices);
    }

    private long insertHeader(K2703107Invoice invoice) throws SQLException {
        String sql = """
                INSERT INTO invoices
                    (invoice_number, order_id, product_total, discount_amount,
                     delivery_fee, tax_amount, final_amount, generated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, invoice.invoiceNumber());
            statement.setLong(2, invoice.orderId());
            statement.setString(3, invoice.productTotal().toPlainString());
            statement.setString(4, invoice.discountAmount().toPlainString());
            statement.setString(5, invoice.deliveryFee().toPlainString());
            statement.setString(6, invoice.taxAmount().toPlainString());
            statement.setString(7, invoice.finalAmount().toPlainString());
            statement.setString(8, invoice.invoiceDate().toString());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) return keys.getLong(1);
            }
        }
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT last_insert_rowid()")) {
            if (result.next()) return result.getLong(1);
        }
        throw new SQLException("Invoice was inserted, but its ID could not be read.");
    }

    private void insertCustomerSnapshot(long invoiceId, K2703107Invoice invoice)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO invoice_customer_details
                    (invoice_id, customer_id, nic, full_name, contact_number,
                     delivery_address, email)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setLong(1, invoiceId);
            statement.setLong(2, invoice.customerId());
            statement.setString(3, invoice.customerNic());
            statement.setString(4, invoice.customerName());
            statement.setString(5, invoice.customerContact());
            statement.setString(6, invoice.deliveryAddress());
            statement.setString(7, invoice.customerEmail());
            statement.executeUpdate();
        }
    }

    private void insertPricingSnapshot(long invoiceId, K2703107Invoice invoice)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO invoice_pricing_details
                    (invoice_id, product_total, discount_amount, delivery_fee,
                     tax_amount, minimum_order_value, final_amount)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setLong(1, invoiceId);
            statement.setString(2, invoice.productTotal().toPlainString());
            statement.setString(3, invoice.discountAmount().toPlainString());
            statement.setString(4, invoice.deliveryFee().toPlainString());
            statement.setString(5, invoice.taxAmount().toPlainString());
            statement.setString(6, invoice.minimumOrderValue().toPlainString());
            statement.setString(7, invoice.finalAmount().toPlainString());
            statement.executeUpdate();
        }
    }

    private void insertItems(long invoiceId, List<K2703107InvoiceItem> items) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO invoice_items
                    (invoice_id, product_id, product_name, category, unit_price,
                     quantity, product_subtotal)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            for (K2703107InvoiceItem item : items) {
                statement.setLong(1, invoiceId);
                statement.setString(2, item.productId());
                statement.setString(3, item.productName());
                statement.setString(4, item.category().name());
                statement.setString(5, item.unitPrice().toPlainString());
                statement.setInt(6, item.quantity());
                statement.setString(7, item.productSubtotal().toPlainString());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void insertCategoryAmounts(long invoiceId,
            List<K2703107InvoiceCategoryAmount> amounts) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO invoice_category_amounts
                    (invoice_id, category, product_total, discount_amount, tax_amount)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            for (K2703107InvoiceCategoryAmount amount : amounts) {
                statement.setLong(1, invoiceId);
                statement.setString(2, amount.category().name());
                statement.setString(3, amount.productTotal().toPlainString());
                statement.setString(4, amount.discountAmount().toPlainString());
                statement.setString(5, amount.taxAmount().toPlainString());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private K2703107Invoice mapInvoice(ResultSet result) throws SQLException {
        long id = result.getLong("invoice_id");
        List<K2703107InvoiceItem> items = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT product_id, product_name, category, unit_price, quantity, product_subtotal
                FROM invoice_items WHERE invoice_id = ? ORDER BY invoice_item_id
                """)) {
            statement.setLong(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) items.add(new K2703107InvoiceItem(
                        rows.getString("product_id"), rows.getString("product_name"),
                        K2703107ProductCategory.valueOf(rows.getString("category")),
                        new BigDecimal(rows.getString("unit_price")), rows.getInt("quantity"),
                        new BigDecimal(rows.getString("product_subtotal"))));
            }
        }
        List<K2703107InvoiceCategoryAmount> categories = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT category, product_total, discount_amount, tax_amount
                FROM invoice_category_amounts WHERE invoice_id = ? ORDER BY category
                """)) {
            statement.setLong(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) categories.add(new K2703107InvoiceCategoryAmount(
                        K2703107ProductCategory.valueOf(rows.getString("category")),
                        new BigDecimal(rows.getString("product_total")),
                        new BigDecimal(rows.getString("discount_amount")),
                        new BigDecimal(rows.getString("tax_amount"))));
            }
        }
        return new K2703107Invoice(
                id, result.getString("invoice_number"), parseDateTime(result.getString("generated_at")),
                result.getLong("order_id"), result.getLong("customer_id"),
                result.getString("nic"), result.getString("full_name"),
                result.getString("contact_number"), result.getString("delivery_address"),
                result.getString("email"), items, categories,
                new BigDecimal(result.getString("product_total")),
                new BigDecimal(result.getString("discount_amount")),
                new BigDecimal(result.getString("delivery_fee")),
                new BigDecimal(result.getString("tax_amount")),
                new BigDecimal(result.getString("minimum_order_value")),
                new BigDecimal(result.getString("final_amount")));
    }

    private static LocalDateTime parseDateTime(String value) {
        return LocalDateTime.parse(value.replace(' ', 'T'));
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
