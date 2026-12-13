package com.freshmart.server;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Serves the local frontend and FreshMart HTTP API routes. */
public final class K2703107HttpServer implements AutoCloseable {
    private static final Gson GSON = new Gson();

    private final HttpServer server;
    private final ExecutorService executor;
    private final Path frontendRoot;
    private boolean started;

    public K2703107HttpServer(int port, Path frontendRoot) throws IOException {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 0 and 65535.");
        }
        this.frontendRoot = Objects.requireNonNull(
                frontendRoot, "Frontend directory is required.")
                .toAbsolutePath().normalize();
        if (!Files.isDirectory(this.frontendRoot)) {
            throw new IOException("Frontend directory does not exist: " + frontendRoot);
        }

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        executor = Executors.newFixedThreadPool(4, runnable -> {
            Thread thread = new Thread(runnable, "freshmart-http");
            thread.setDaemon(false);
            return thread;
        });
        server.setExecutor(executor);
        server.createContext("/api/health", this::handleHealth);
        server.createContext("/api/dashboard", new K2703107DashboardApiHandler());
        server.createContext("/api/products", new K2703107ProductApiHandler());
        server.createContext("/api/customers", new K2703107CustomerApiHandler());
        server.createContext("/api/catalogue", new K2703107CatalogueApiHandler());
        server.createContext("/api/orders", new K2703107OrderApiHandler());
        server.createContext("/api/invoices", new K2703107InvoiceApiHandler());
        server.createContext("/api/", this::handleUnknownApi);
        server.createContext("/", this::handleFrontend);
    }

    public synchronized void start() {
        if (started) {
            throw new IllegalStateException("FreshMart HTTP server has already started.");
        }
        server.start();
        started = true;
    }

    public String applicationUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        if (!"/api/health".equals(exchange.getRequestURI().getPath())) {
            sendJson(exchange, 404, Map.of("error", "API endpoint not found."));
            return;
        }
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendJson(exchange, 405, Map.of("error", "Only GET is supported."));
            return;
        }
        sendJson(exchange, 200, Map.of("status", "UP", "application", "FreshMart"));
    }

    private void handleUnknownApi(HttpExchange exchange) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendJson(exchange, 405, Map.of("error", "Only GET is supported."));
            return;
        }
        sendJson(exchange, 404, Map.of("error", "API endpoint not found."));
    }

    private void handleFrontend(HttpExchange exchange) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendText(exchange, 405, "Only GET is supported.");
            return;
        }

        String requestPath = exchange.getRequestURI().getPath();
        if (requestPath == null || requestPath.isBlank() || "/".equals(requestPath)) {
            requestPath = "/index.html";
        }

        Path requestedFile = frontendRoot.resolve(requestPath.substring(1)).normalize();
        if (!requestedFile.startsWith(frontendRoot) || !Files.isRegularFile(requestedFile)) {
            sendText(exchange, 404, "Frontend file not found.");
            return;
        }

        if (containsSymbolicLink(requestedFile)) {
            sendText(exchange, 404, "Frontend file not found.");
            return;
        }

        String contentType = contentType(requestedFile);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        byte[] content = Files.readAllBytes(requestedFile);
        sendBytes(exchange, 200, content);
    }

    private boolean containsSymbolicLink(Path file) {
        Path current = frontendRoot;
        if (Files.isSymbolicLink(current)) {
            return true;
        }
        for (Path component : frontendRoot.relativize(file)) {
            current = current.resolve(component);
            if (Files.isSymbolicLink(current)) {
                return true;
            }
        }
        return false;
    }

    private static String contentType(Path file) {
        String name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (name.endsWith(".json")) return "application/json; charset=utf-8";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        sendBytes(exchange, status, GSON.toJson(payload).getBytes(StandardCharsets.UTF_8));
    }

    private static void sendText(HttpExchange exchange, int status, String message)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        sendBytes(exchange, status, message.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange exchange, int status, byte[] content)
            throws IOException {
        try (exchange) {
            exchange.sendResponseHeaders(status, content.length);
            exchange.getResponseBody().write(content);
        }
    }

    @Override
    public synchronized void close() {
        if (started) {
            server.stop(1);
            started = false;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException exception) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
