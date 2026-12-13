
package com.freshmart.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.math.BigDecimal;
import java.math.RoundingMode;

public class K2703107DatabaseInitializer {

    public static void initialize() {

        try (Connection connection =
                     K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {

            // Products
            statement.execute("""
                CREATE TABLE IF NOT EXISTS products (
                    product_id TEXT PRIMARY KEY,
                    product_name TEXT NOT NULL,
                    category TEXT NOT NULL CHECK (
                        category IN (
                            'VEGETABLES',
                            'FRUITS',
                            'DAIRY',
                            'HOUSEHOLD_ESSENTIALS'
                        )
                    ),
                    unit_price TEXT NOT NULL CHECK (
                        CAST(unit_price AS NUMERIC) > 0
                        AND (instr(unit_price, '.') = 0
                             OR length(unit_price) - instr(unit_price, '.') <= 2)
                    ),
                    stock_quantity INTEGER NOT NULL DEFAULT 0
                        CHECK (stock_quantity >= 0),
                    stock_status TEXT NOT NULL CHECK (
                        stock_status IN (
                            'IN_STOCK',
                            'LOW_STOCK',
                            'OUT_OF_STOCK'
                        )
                    ),
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
            """);

            // Customers
            statement.execute("""
                CREATE TABLE IF NOT EXISTS customers (
                    customer_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    nic TEXT NOT NULL UNIQUE,
                    full_name TEXT NOT NULL,
                    contact_number TEXT NOT NULL,
                    delivery_address TEXT NOT NULL,
                    email TEXT NOT NULL UNIQUE,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
            """);

            // Orders
            statement.execute("""
                CREATE TABLE IF NOT EXISTS orders (
                    order_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    customer_id INTEGER NOT NULL,
                    delivery_date TEXT NOT NULL,
                    delivery_time_slot TEXT NOT NULL,
                    order_status TEXT NOT NULL CHECK (
                        order_status IN (
                            'PLACED',
                            'OUT_FOR_DELIVERY',
                            'DELIVERED',
                            'CANCELLED'
                        )
                    ),
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

                    FOREIGN KEY (customer_id)
                        REFERENCES customers(customer_id)
                )
            """);

            // Order items
            statement.execute("""
                CREATE TABLE IF NOT EXISTS order_items (
                    order_item_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    order_id INTEGER NOT NULL,
                    product_id TEXT NOT NULL,
                    product_name TEXT NOT NULL,
                    category TEXT NOT NULL,
                    unit_price TEXT NOT NULL CHECK (
                        CAST(unit_price AS NUMERIC) > 0
                        AND (instr(unit_price, '.') = 0
                             OR length(unit_price) - instr(unit_price, '.') <= 2)
                    ),
                    quantity INTEGER NOT NULL CHECK (quantity > 0),

                    FOREIGN KEY (order_id)
                        REFERENCES orders(order_id)
                        ON DELETE CASCADE
                )
            """);

            // Invoices
            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoices (
                    invoice_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    invoice_number TEXT NOT NULL UNIQUE,
                    order_id INTEGER NOT NULL UNIQUE,
                    product_total TEXT NOT NULL,
                    discount_amount TEXT NOT NULL,
                    delivery_fee TEXT NOT NULL,
                    tax_amount TEXT NOT NULL,
                    final_amount TEXT NOT NULL,
                    generated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

                    FOREIGN KEY (order_id)
                        REFERENCES orders(order_id)
                )
            """);

            // Immutable invoice snapshots keep billing details after catalogue/account edits.
            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoice_customer_details (
                    invoice_id INTEGER PRIMARY KEY,
                    customer_id INTEGER NOT NULL,
                    nic TEXT NOT NULL,
                    full_name TEXT NOT NULL,
                    contact_number TEXT NOT NULL,
                    delivery_address TEXT NOT NULL,
                    email TEXT NOT NULL,
                    FOREIGN KEY (invoice_id) REFERENCES invoices(invoice_id) ON DELETE CASCADE,
                    FOREIGN KEY (customer_id) REFERENCES customers(customer_id)
                )
            """);

            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoice_pricing_details (
                    invoice_id INTEGER PRIMARY KEY,
                    product_total TEXT NOT NULL,
                    discount_amount TEXT NOT NULL,
                    delivery_fee TEXT NOT NULL,
                    tax_amount TEXT NOT NULL,
                    minimum_order_value TEXT NOT NULL,
                    final_amount TEXT NOT NULL,
                    FOREIGN KEY (invoice_id) REFERENCES invoices(invoice_id) ON DELETE CASCADE
                )
            """);

            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoice_items (
                    invoice_item_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    invoice_id INTEGER NOT NULL,
                    product_id TEXT NOT NULL,
                    product_name TEXT NOT NULL,
                    category TEXT NOT NULL CHECK (category IN (
                        'VEGETABLES', 'FRUITS', 'DAIRY', 'HOUSEHOLD_ESSENTIALS'
                    )),
                    unit_price TEXT NOT NULL,
                    quantity INTEGER NOT NULL CHECK (quantity > 0),
                    product_subtotal TEXT NOT NULL,
                    FOREIGN KEY (invoice_id) REFERENCES invoices(invoice_id) ON DELETE CASCADE
                )
            """);

            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoice_category_amounts (
                    invoice_id INTEGER NOT NULL,
                    category TEXT NOT NULL CHECK (category IN (
                        'VEGETABLES', 'FRUITS', 'DAIRY', 'HOUSEHOLD_ESSENTIALS'
                    )),
                    product_total TEXT NOT NULL,
                    discount_amount TEXT NOT NULL,
                    tax_amount TEXT NOT NULL,
                    PRIMARY KEY (invoice_id, category),
                    FOREIGN KEY (invoice_id) REFERENCES invoices(invoice_id) ON DELETE CASCADE
                )
            """);

            // Durable in-app notifications are committed with order status changes.
            statement.execute("""
                CREATE TABLE IF NOT EXISTS order_notifications (
                    notification_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    order_id INTEGER NOT NULL,
                    customer_id INTEGER NOT NULL,
                    previous_status TEXT CHECK (
                        previous_status IS NULL OR previous_status IN (
                            'PLACED',
                            'OUT_FOR_DELIVERY',
                            'DELIVERED',
                            'CANCELLED'
                        )
                    ),
                    new_status TEXT NOT NULL CHECK (
                        new_status IN (
                            'PLACED',
                            'OUT_FOR_DELIVERY',
                            'DELIVERED',
                            'CANCELLED'
                        )
                    ),
                    changed_at TEXT NOT NULL,
                    message TEXT NOT NULL CHECK (length(trim(message)) > 0),

                    FOREIGN KEY (order_id)
                        REFERENCES orders(order_id)
                        ON DELETE CASCADE,
                    FOREIGN KEY (customer_id)
                        REFERENCES customers(customer_id)
                        ON DELETE CASCADE
                )
            """);
            migrateOrderNotifications(connection);
            migrateLegacyMonetaryColumns(connection);

            // Database indexes
            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_products_category
                ON products(category)
            """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_products_name
                ON products(product_name)
            """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_orders_customer
                ON orders(customer_id)
            """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_order_notifications_customer
                ON order_notifications(customer_id, changed_at DESC, notification_id DESC)
            """);

            statement.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS idx_order_notifications_order_status
                ON order_notifications(order_id, new_status)
            """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_invoices_customer
                ON invoice_customer_details(customer_id, invoice_id)
            """);

            System.out.println("FreshMart database initialized successfully!");

        } catch (SQLException exception) {

            System.err.println(
                    "Database initialization failed: "
                            + exception.getMessage()
            );

            throw new IllegalStateException(
                    "Unable to initialize FreshMart database.",
                    exception
            );
        }
    }

    /**
     * Converts legacy REAL monetary columns to canonical decimal text. Existing values are
     * interpreted as LKR amounts and rounded to cents using Java BigDecimal/HALF_UP;
     * unrelated rows and identifiers are copied unchanged. Rebuilds run with foreign keys
     * temporarily disabled and are committed atomically, then the references are checked.
     */
    private static void migrateLegacyMonetaryColumns(Connection connection) throws SQLException {
        if (!hasLegacyRealColumn(connection, "products", "unit_price")
                && !hasLegacyRealColumn(connection, "order_items", "unit_price")
                && !hasLegacyRealColumn(connection, "invoices", "product_total")) {
            return;
        }

        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = OFF");
        }
        boolean restoreAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            if (hasLegacyRealColumn(connection, "products", "unit_price")) {
                statement.execute("""
                        CREATE TABLE products_monetary (
                            product_id TEXT PRIMARY KEY,
                            product_name TEXT NOT NULL,
                            category TEXT NOT NULL CHECK (category IN (
                                'VEGETABLES', 'FRUITS', 'DAIRY', 'HOUSEHOLD_ESSENTIALS')),
                            unit_price TEXT NOT NULL CHECK (
                                CAST(unit_price AS NUMERIC) > 0
                                AND (instr(unit_price, '.') = 0
                                     OR length(unit_price) - instr(unit_price, '.') <= 2)),
                            stock_quantity INTEGER NOT NULL DEFAULT 0 CHECK (stock_quantity >= 0),
                            stock_status TEXT NOT NULL CHECK (stock_status IN (
                                'IN_STOCK', 'LOW_STOCK', 'OUT_OF_STOCK')),
                            created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                        )
                        """);
                copyLegacyProducts(connection);
                statement.execute("DROP TABLE products");
                statement.execute("ALTER TABLE products_monetary RENAME TO products");
            }

            if (hasLegacyRealColumn(connection, "order_items", "unit_price")) {
                statement.execute("""
                        CREATE TABLE order_items_monetary (
                            order_item_id INTEGER PRIMARY KEY AUTOINCREMENT,
                            order_id INTEGER NOT NULL,
                            product_id TEXT NOT NULL,
                            product_name TEXT NOT NULL,
                            category TEXT NOT NULL,
                            unit_price TEXT NOT NULL CHECK (
                                CAST(unit_price AS NUMERIC) > 0
                                AND (instr(unit_price, '.') = 0
                                     OR length(unit_price) - instr(unit_price, '.') <= 2)),
                            quantity INTEGER NOT NULL CHECK (quantity > 0),
                            FOREIGN KEY (order_id) REFERENCES orders(order_id) ON DELETE CASCADE
                        )
                        """);
                copyLegacyOrderItems(connection);
                statement.execute("DROP TABLE order_items");
                statement.execute("ALTER TABLE order_items_monetary RENAME TO order_items");
            }

            if (hasLegacyRealColumn(connection, "invoices", "product_total")) {
                statement.execute("""
                        CREATE TABLE invoices_monetary (
                            invoice_id INTEGER PRIMARY KEY AUTOINCREMENT,
                            invoice_number TEXT NOT NULL UNIQUE,
                            order_id INTEGER NOT NULL UNIQUE,
                            product_total TEXT NOT NULL,
                            discount_amount TEXT NOT NULL,
                            delivery_fee TEXT NOT NULL,
                            tax_amount TEXT NOT NULL,
                            final_amount TEXT NOT NULL,
                            generated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            FOREIGN KEY (order_id) REFERENCES orders(order_id)
                        )
                        """);
                copyLegacyInvoices(connection);
                statement.execute("DROP TABLE invoices");
                statement.execute("ALTER TABLE invoices_monetary RENAME TO invoices");
            }
            connection.commit();
        } catch (SQLException failure) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        } finally {
            if (restoreAutoCommit && !connection.isClosed()) connection.setAutoCommit(true);
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
        }

        try (Statement statement = connection.createStatement();
             java.sql.ResultSet violations = statement.executeQuery("PRAGMA foreign_key_check")) {
            if (violations.next()) {
                throw new SQLException("Foreign-key validation failed after monetary migration.");
            }
        }
    }

    private static boolean hasLegacyRealColumn(
            Connection connection, String table, String column) throws SQLException {
        try (Statement statement = connection.createStatement();
             java.sql.ResultSet columns = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (columns.next()) {
                if (column.equals(columns.getString("name"))) {
                    return "REAL".equalsIgnoreCase(columns.getString("type"));
                }
            }
            throw new SQLException("Expected monetary column is missing: " + table + "." + column);
        }
    }

    private static void copyLegacyProducts(Connection connection) throws SQLException {
        String insertSql = """
                INSERT INTO products_monetary
                    (product_id, product_name, category, unit_price,
                     stock_quantity, stock_status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (Statement select = connection.createStatement();
             ResultSet rows = select.executeQuery("SELECT * FROM products");
             PreparedStatement insert = connection.prepareStatement(insertSql)) {
            while (rows.next()) {
                insert.setString(1, rows.getString("product_id"));
                insert.setString(2, rows.getString("product_name"));
                insert.setString(3, rows.getString("category"));
                insert.setString(4, legacyMoney(rows.getString("unit_price")));
                insert.setInt(5, rows.getInt("stock_quantity"));
                insert.setString(6, rows.getString("stock_status"));
                insert.setString(7, rows.getString("created_at"));
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static void copyLegacyOrderItems(Connection connection) throws SQLException {
        String insertSql = """
                INSERT INTO order_items_monetary
                    (order_item_id, order_id, product_id, product_name,
                     category, unit_price, quantity)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (Statement select = connection.createStatement();
             ResultSet rows = select.executeQuery("SELECT * FROM order_items");
             PreparedStatement insert = connection.prepareStatement(insertSql)) {
            while (rows.next()) {
                insert.setLong(1, rows.getLong("order_item_id"));
                insert.setLong(2, rows.getLong("order_id"));
                insert.setString(3, rows.getString("product_id"));
                insert.setString(4, rows.getString("product_name"));
                insert.setString(5, rows.getString("category"));
                insert.setString(6, legacyMoney(rows.getString("unit_price")));
                insert.setInt(7, rows.getInt("quantity"));
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static void copyLegacyInvoices(Connection connection) throws SQLException {
        String insertSql = """
                INSERT INTO invoices_monetary
                    (invoice_id, invoice_number, order_id, product_total,
                     discount_amount, delivery_fee, tax_amount, final_amount, generated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Statement select = connection.createStatement();
             ResultSet rows = select.executeQuery("SELECT * FROM invoices");
             PreparedStatement insert = connection.prepareStatement(insertSql)) {
            while (rows.next()) {
                insert.setLong(1, rows.getLong("invoice_id"));
                insert.setString(2, rows.getString("invoice_number"));
                insert.setLong(3, rows.getLong("order_id"));
                insert.setString(4, legacyMoney(rows.getString("product_total")));
                insert.setString(5, legacyMoney(rows.getString("discount_amount")));
                insert.setString(6, legacyMoney(rows.getString("delivery_fee")));
                insert.setString(7, legacyMoney(rows.getString("tax_amount")));
                insert.setString(8, legacyMoney(rows.getString("final_amount")));
                insert.setString(9, rows.getString("generated_at"));
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static String legacyMoney(String value) throws SQLException {
        try {
            return new BigDecimal(value).setScale(2, RoundingMode.HALF_UP).toPlainString();
        } catch (NumberFormatException | ArithmeticException exception) {
            throw new SQLException("A legacy monetary value cannot be migrated safely.", exception);
        }
    }

    /** Upgrades notification rows created before optional prior status and messages. */
    private static void migrateOrderNotifications(Connection connection) throws SQLException {
        boolean previousStatusRequired = false;
        boolean hasMessage = false;
        try (Statement statement = connection.createStatement();
             java.sql.ResultSet columns = statement.executeQuery(
                     "PRAGMA table_info(order_notifications)")) {
            while (columns.next()) {
                String name = columns.getString("name");
                if ("previous_status".equals(name)) {
                    previousStatusRequired = columns.getInt("notnull") == 1;
                } else if ("message".equals(name)) {
                    hasMessage = true;
                }
            }
        }
        if (!previousStatusRequired && hasMessage) return;

        boolean restoreAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE order_notifications_migration (
                        notification_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        order_id INTEGER NOT NULL,
                        customer_id INTEGER NOT NULL,
                        previous_status TEXT CHECK (previous_status IS NULL OR previous_status IN (
                            'PLACED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED'
                        )),
                        new_status TEXT NOT NULL CHECK (new_status IN (
                            'PLACED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED'
                        )),
                        changed_at TEXT NOT NULL,
                        message TEXT NOT NULL CHECK (length(trim(message)) > 0),
                        FOREIGN KEY (order_id) REFERENCES orders(order_id) ON DELETE CASCADE,
                        FOREIGN KEY (customer_id) REFERENCES customers(customer_id) ON DELETE CASCADE
                    )
                    """);
            String messageExpression = hasMessage ? "message" : "CASE new_status "
                    + "WHEN 'PLACED' THEN 'Your order #' || order_id || ' has been placed successfully.' "
                    + "WHEN 'OUT_FOR_DELIVERY' THEN 'Your order #' || order_id || ' is out for delivery.' "
                    + "WHEN 'DELIVERED' THEN 'Your order #' || order_id || ' has been delivered.' "
                    + "WHEN 'CANCELLED' THEN 'Your order #' || order_id || ' has been cancelled.' END";
            statement.execute("""
                    INSERT INTO order_notifications_migration
                        (notification_id, order_id, customer_id, previous_status,
                         new_status, changed_at, message)
                    SELECT notification_id, order_id, customer_id, previous_status,
                           new_status, changed_at, %s
                    FROM order_notifications
                    """.formatted(messageExpression));
            statement.execute("DROP TABLE order_notifications");
            statement.execute("ALTER TABLE order_notifications_migration "
                    + "RENAME TO order_notifications");
            connection.commit();
        } catch (SQLException failure) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        } finally {
            if (restoreAutoCommit && !connection.isClosed()) {
                connection.setAutoCommit(true);
            }
        }
    }
}
