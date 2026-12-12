package com.freshmart;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.server.K2703107HttpServer;

import java.io.IOException;
import java.nio.file.Path;

/** Local application entry point for FreshMart. */
public final class Main {
    private static final int DEFAULT_PORT = 8080;

    private Main() {
    }

    public static void main(String[] args) {
        int port = Integer.getInteger("freshmart.port", DEFAULT_PORT);
        try {
            K2703107DatabaseInitializer.initialize();
            K2703107HttpServer server = new K2703107HttpServer(
                    port, Path.of("frontend"));
            server.start();

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                server.close();
                System.out.println("FreshMart server stopped.");
            }, "freshmart-shutdown"));

            System.out.println("FreshMart is running at " + server.applicationUrl());
            System.out.println("Press Ctrl+C to stop the server.");
        } catch (IOException | RuntimeException exception) {
            System.err.println("FreshMart could not start: " + exception.getMessage());
            System.exit(1);
        }
    }
}
