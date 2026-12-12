package com.freshmart.server;

import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.repository.K2703107ProductRepository;
import com.freshmart.service.K2703107ProductCatalogue;
import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Read-only customer-facing product catalogue API. */
public final class K2703107CatalogueApiHandler implements HttpHandler {
    private static final String COLLECTION_PATH = "/api/catalogue";
    private static final Gson GSON = new Gson();

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET");
                sendJson(exchange, 405, Map.of("error", "Only GET is supported for the catalogue."));
                return;
            }
            if (COLLECTION_PATH.equals(path) || (COLLECTION_PATH + "/").equals(path)) {
                listProducts(exchange);
                return;
            }
            if (!path.startsWith(COLLECTION_PATH + "/")) {
                sendJson(exchange, 404, Map.of("error", "Catalogue endpoint not found."));
                return;
            }
            String productId = path.substring((COLLECTION_PATH + "/").length());
            if (productId.isBlank() || productId.contains("/")
                    || ".".equals(productId) || "..".equals(productId)) {
                throw new ApiException(400, "Product ID is invalid.");
            }
            try (K2703107ProductRepository repository = new K2703107ProductRepository()) {
                K2703107Product product = repository.findById(productId.trim())
                        .orElseThrow(() -> new ApiException(404, "Product was not found."));
                sendJson(exchange, 200, product);
            }
        } catch (ApiException exception) {
            sendJson(exchange, exception.status(), Map.of("error", exception.getMessage()));
        } catch (SQLException exception) {
            System.err.println("Catalogue API database operation failed: " + exception.getMessage());
            sendJson(exchange, 500, Map.of("error", "The catalogue request could not be completed."));
        } catch (RuntimeException exception) {
            System.err.println("Catalogue API request failed: " + exception.getMessage());
            sendJson(exchange, 500, Map.of("error", "The catalogue request could not be completed."));
        }
    }

    private static void listProducts(HttpExchange exchange) throws IOException, SQLException {
        Map<String, String> parameters = parseQuery(exchange.getRequestURI().getRawQuery());
        for (String key : parameters.keySet()) {
            if (!List.of("category", "search").contains(key)) {
                throw new ApiException(400, "Unsupported catalogue query parameter: " + key + ".");
            }
        }
        Optional<K2703107ProductCategory> category = Optional.empty();
        String categoryValue = parameters.get("category");
        if (categoryValue != null && !categoryValue.isBlank()) {
            try {
                category = Optional.of(K2703107ProductCategory.valueOf(categoryValue));
            } catch (IllegalArgumentException exception) {
                throw new ApiException(400, "Unsupported category value.");
            }
        }
        String search = parameters.getOrDefault("search", "").trim();

        try (K2703107ProductRepository repository = new K2703107ProductRepository()) {
            K2703107ProductCatalogue catalogue = new K2703107ProductCatalogue(repository);
            List<K2703107Product> products;
            if (!search.isEmpty()) {
                products = catalogue.search(search);
                if (category.isPresent()) {
                    K2703107ProductCategory selectedCategory = category.get();
                    products = products.stream()
                            .filter(product -> product.category() == selectedCategory)
                            .toList();
                }
            } else if (category.isPresent()) {
                products = catalogue.browseByCategory(category.get());
            } else {
                products = catalogue.browseAllProducts();
            }
            // Deliberately include unavailable products so customers can see their stock status.
            sendJson(exchange, 200, products);
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> parameters = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return parameters;
        try {
            for (String pair : rawQuery.split("&", -1)) {
                String[] parts = pair.split("=", 2);
                String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
                String value = parts.length == 2
                        ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
                if (parameters.putIfAbsent(key, value) != null) {
                    throw new ApiException(400, "A catalogue query parameter was repeated.");
                }
            }
            return parameters;
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, "Catalogue query parameters are malformed.");
        }
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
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

        private int status() {
            return status;
        }
    }
}
