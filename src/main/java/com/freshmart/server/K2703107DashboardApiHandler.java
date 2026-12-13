package com.freshmart.server;

import com.freshmart.service.K2703107DashboardService;
import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Map;

/** Read-only API for the dashboard overview. */
public final class K2703107DashboardApiHandler implements HttpHandler {
    private static final String ENDPOINT = "/api/dashboard/overview";
    private static final Gson GSON = new Gson();

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            if (!ENDPOINT.equals(exchange.getRequestURI().getPath())) {
                send(exchange, 404, Map.of("error", "Dashboard API endpoint not found."));
                return;
            }
            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET");
                send(exchange, 405, Map.of("error", "Only GET is supported for the dashboard."));
                return;
            }
            try (K2703107DashboardService service = new K2703107DashboardService()) {
                send(exchange, 200, service.getOverview());
            }
        } catch (SQLException exception) {
            System.err.println("Dashboard API database operation failed: " + exception.getMessage());
            send(exchange, 500, Map.of("error", "Dashboard data could not be loaded."));
        } catch (RuntimeException exception) {
            System.err.println("Dashboard API request failed: " + exception.getMessage());
            send(exchange, 500, Map.of("error", "Dashboard data could not be loaded."));
        }
    }

    private static void send(HttpExchange exchange, int status, Object payload) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        byte[] body = GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
        try (exchange) {
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
