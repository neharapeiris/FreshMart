package com.freshmart.repository;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107CustomerNotification;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107OrderStatusChangeEvent;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Persistence operations for durable in-app customer notifications. */
public final class K2703107NotificationRepository implements AutoCloseable {
    private final Connection connection;

    public K2703107NotificationRepository() throws SQLException {
        this(K2703107DatabaseConfig.getConnection());
    }

    /** Uses the supplied connection; notification writes participate in its transaction. */
    public K2703107NotificationRepository(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "Connection is required.");
    }

    /** Writes the durable notification inside the active order-status transaction. */
    public void saveNotification(K2703107OrderStatusChangeEvent event) throws SQLException {
        Objects.requireNonNull(event, "Status-change event is required.");
        if (connection.getAutoCommit()) {
            throw new SQLException("Notification saving requires an active transaction.");
        }
        String sql = """
                INSERT INTO order_notifications
                    (order_id, customer_id, previous_status, new_status, changed_at, message)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, event.orderId());
            statement.setLong(2, event.customerId());
            if (event.previousStatus() == null) {
                statement.setNull(3, java.sql.Types.VARCHAR);
            } else {
                statement.setString(3, event.previousStatus().name());
            }
            statement.setString(4, event.newStatus().name());
            statement.setString(5, event.changedAt().toString());
            statement.setString(6, event.message());
            statement.executeUpdate();
        }
    }

    public List<K2703107CustomerNotification> findByCustomerId(long customerId)
            throws SQLException {
        if (customerId <= 0) {
            throw new IllegalArgumentException("Customer ID must be positive.");
        }
        String sql = """
                SELECT notification_id, order_id, customer_id,
                       previous_status, new_status, changed_at, message
                FROM order_notifications
                WHERE customer_id = ?
                ORDER BY julianday(changed_at) DESC, notification_id DESC
                """;
        List<K2703107CustomerNotification> notifications = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, customerId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String previousStatus = resultSet.getString("previous_status");
                    notifications.add(new K2703107CustomerNotification(
                            resultSet.getLong("notification_id"),
                            resultSet.getLong("order_id"),
                            resultSet.getLong("customer_id"),
                            previousStatus == null ? null : K2703107OrderStatus.valueOf(previousStatus),
                            K2703107OrderStatus.valueOf(resultSet.getString("new_status")),
                            Instant.parse(resultSet.getString("changed_at")),
                            resultSet.getString("message")));
                }
            }
        }
        return notifications;
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
