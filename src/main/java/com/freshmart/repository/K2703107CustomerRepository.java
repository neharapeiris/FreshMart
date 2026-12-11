package com.freshmart.repository;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107Customer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** SQLite persistence operations for FreshMart customers. */
public final class K2703107CustomerRepository implements AutoCloseable {
    private final Connection connection;

    /** Opens a connection using the project's existing database configuration. */
    public K2703107CustomerRepository() throws SQLException {
        this(K2703107DatabaseConfig.getConnection());
    }

    /** Uses and owns the supplied connection; close this repository when finished. */
    public K2703107CustomerRepository(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "Connection is required.");
    }

    /** Registers a new customer and returns the persisted record with its generated ID. */
    public K2703107Customer registerCustomer(K2703107Customer customer) throws SQLException {
        Objects.requireNonNull(customer, "Customer is required.");
        if (customer.isRegistered()) {
            throw new IllegalArgumentException("Only an unregistered customer can be added.");
        }

        String sql = """
                INSERT INTO customers (nic, full_name, contact_number, delivery_address, email)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement =
                     connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindDetails(statement, customer);
            statement.executeUpdate();

            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return withId(customer, keys.getLong(1));
                }
            }
        }

        // SQLite JDBC normally returns the generated key; this fallback remains connection-local.
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT last_insert_rowid()")) {
            if (resultSet.next()) {
                return withId(customer, resultSet.getLong(1));
            }
        }
        throw new SQLException("Customer was inserted, but its generated ID could not be read.");
    }

    public Optional<K2703107Customer> findById(long customerId) throws SQLException {
        if (customerId <= 0) {
            throw new IllegalArgumentException("Customer ID must be positive.");
        }
        String sql = "SELECT * FROM customers WHERE customer_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, customerId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next()
                        ? Optional.of(mapCustomer(resultSet))
                        : Optional.empty();
            }
        }
    }

    public Optional<K2703107Customer> findByNic(String nic) throws SQLException {
        String sql = "SELECT * FROM customers WHERE nic = ? COLLATE NOCASE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, requireText(nic, "NIC"));
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next()
                        ? Optional.of(mapCustomer(resultSet))
                        : Optional.empty();
            }
        }
    }

    /** Searches partial matches in NIC, name, email, and contact number. */
    public List<K2703107Customer> search(String query) throws SQLException {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String sql = """
                SELECT * FROM customers
                WHERE nic LIKE ? COLLATE NOCASE
                   OR full_name LIKE ? COLLATE NOCASE
                   OR email LIKE ? COLLATE NOCASE
                   OR contact_number LIKE ?
                ORDER BY full_name COLLATE NOCASE, customer_id
                """;
        String pattern = "%" + query.trim() + "%";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 1; index <= 4; index++) {
                statement.setString(index, pattern);
            }
            return readCustomers(statement);
        }
    }

    /** Updates customer details by immutable database ID; returns false if not found. */
    public boolean updateCustomer(K2703107Customer customer) throws SQLException {
        Objects.requireNonNull(customer, "Customer is required.");
        if (!customer.isRegistered()) {
            throw new IllegalArgumentException("A registered customer ID is required for updates.");
        }

        String sql = """
                UPDATE customers
                SET nic = ?, full_name = ?, contact_number = ?, delivery_address = ?, email = ?
                WHERE customer_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindDetails(statement, customer);
            statement.setLong(6, customer.customerId());
            return statement.executeUpdate() > 0;
        }
    }

    /**
     * Removes a customer only when no order refers to that customer.
     * SQLite's existing foreign key rejects deletion when order history exists.
     */
    public boolean removeCustomer(long customerId) throws SQLException {
        if (customerId <= 0) {
            throw new IllegalArgumentException("Customer ID must be positive.");
        }
        String sql = "DELETE FROM customers WHERE customer_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, customerId);
            return statement.executeUpdate() > 0;
        }
    }

    public List<K2703107Customer> listCustomers() throws SQLException {
        String sql = "SELECT * FROM customers ORDER BY full_name COLLATE NOCASE, customer_id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            return readCustomers(statement);
        }
    }

    private List<K2703107Customer> readCustomers(PreparedStatement statement) throws SQLException {
        List<K2703107Customer> customers = new ArrayList<>();
        try (ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                customers.add(mapCustomer(resultSet));
            }
        }
        return customers;
    }

    private static K2703107Customer mapCustomer(ResultSet resultSet) throws SQLException {
        return new K2703107Customer(
                resultSet.getLong("customer_id"),
                resultSet.getString("nic"),
                resultSet.getString("full_name"),
                resultSet.getString("contact_number"),
                resultSet.getString("delivery_address"),
                resultSet.getString("email"));
    }

    private static void bindDetails(PreparedStatement statement, K2703107Customer customer)
            throws SQLException {
        statement.setString(1, customer.nic());
        statement.setString(2, customer.fullName());
        statement.setString(3, customer.contactNumber());
        statement.setString(4, customer.deliveryAddress());
        statement.setString(5, customer.email());
    }

    private static K2703107Customer withId(K2703107Customer customer, long customerId) {
        return new K2703107Customer(customerId, customer.nic(), customer.fullName(),
                customer.contactNumber(), customer.deliveryAddress(), customer.email());
    }

    private static String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return value.trim();
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
