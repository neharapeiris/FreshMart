package com.freshmart.server;

import com.freshmart.model.K2703107Invoice;
import com.freshmart.repository.K2703107InvoiceRepository;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonPrimitive;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Map;

/** Read-only invoice retrieval API. */
public final class K2703107InvoiceApiHandler implements HttpHandler {
    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(LocalDateTime.class,
                    (com.google.gson.JsonSerializer<LocalDateTime>) (value, type, context) ->
                            new JsonPrimitive(value.toString()))
            .create();

    static Gson json() {
        return GSON;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET");
                send(exchange, 405, Map.of("error", "Only GET is supported for invoices."));
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String prefix = "/api/invoices/";
            if (!path.startsWith(prefix)) {
                send(exchange, 404, Map.of("error", "Invoice API endpoint not found."));
                return;
            }
            long invoiceId = parseId(path.substring(prefix.length()));
            try (K2703107InvoiceRepository repository = new K2703107InvoiceRepository()) {
                K2703107Invoice invoice = repository.findById(invoiceId)
                        .orElseThrow(() -> new ApiException(404, "Invoice was not found."));
                send(exchange, 200, invoice);
            }
        } catch (ApiException exception) {
            send(exchange, exception.status, Map.of("error", exception.getMessage()));
        } catch (IllegalArgumentException exception) {
            send(exchange, 400, Map.of("error", "Invoice ID must be a positive whole number."));
        } catch (SQLException exception) {
            System.err.println("Invoice API database operation failed: " + exception.getMessage());
            send(exchange, 500, Map.of("error", "The invoice request could not be completed."));
        }
    }

    private static long parseId(String rawId) {
        if (rawId == null || !rawId.matches("[0-9]{1,18}")) {
            throw new IllegalArgumentException("Invalid invoice ID.");
        }
        long id = Long.parseLong(rawId);
        if (id <= 0) throw new IllegalArgumentException("Invalid invoice ID.");
        return id;
    }

    private static void send(HttpExchange exchange, int status, Object payload) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        byte[] body = GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
        try (exchange) {
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static final class ApiException extends RuntimeException {
        private final int status;

        private ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
