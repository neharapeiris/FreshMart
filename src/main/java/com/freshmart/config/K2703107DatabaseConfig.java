
package com.freshmart.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public final class K2703107DatabaseConfig {

    private static final String DATABASE_DIRECTORY = "data";
    private static final String DATABASE_NAME = "freshmart.db";

    private K2703107DatabaseConfig() {
    }

    public static Connection getConnection() throws SQLException {

        try {
            Path databaseDirectory = Path.of(
                    System.getProperty("user.dir"),
                    DATABASE_DIRECTORY
            );

            Files.createDirectories(databaseDirectory);

            Path databasePath = databaseDirectory.resolve(DATABASE_NAME);

            String url = "jdbc:sqlite:" + databasePath.toAbsolutePath();

            Connection connection = DriverManager.getConnection(url);

            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }

            return connection;

        } catch (java.io.IOException exception) {
            throw new SQLException(
                    "Unable to create database directory.",
                    exception
            );
        }
    }
}
