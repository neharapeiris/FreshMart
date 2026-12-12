package com.freshmart.server;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import com.freshmart.repository.K2703107ProductRepository;
import com.freshmart.service.K2703107ProductCatalogue;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107CatalogueApiHandlerTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107ProductRepository repository;
    private K2703107HttpServer server;
    private HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        repository = new K2703107ProductRepository();
        repository.addProduct(product("VEG-01", "Carrot", K2703107ProductCategory.VEGETABLES,
                20, K2703107StockStatus.IN_STOCK));
        repository.addProduct(product("DAI-02", "Milk", K2703107ProductCategory.DAIRY,
                0, K2703107StockStatus.OUT_OF_STOCK));
        repository.addProduct(product("FRU-03", "Green Apple", K2703107ProductCategory.FRUITS,
                6, K2703107StockStatus.LOW_STOCK));

        Path frontend = temporaryDirectory.resolve("frontend");
        Files.createDirectories(frontend);
        Files.writeString(frontend.resolve("index.html"), "<main>test</main>");
        server = new K2703107HttpServer(0, frontend);
        server.start();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() throws SQLException {
        try {
            if (server != null) server.close();
            if (repository != null) repository.close();
        } finally {
            if (originalUserDirectory == null) System.clearProperty("user.dir");
            else System.setProperty("user.dir", originalUserDirectory);
        }
    }

    @Test
    void listsCatalogueAndKeepsUnavailableProductsVisible() throws Exception {
        HttpResponse<String> response = request("/api/catalogue");
        JsonArray products = jsonArray(response);

        assertEquals(200, response.statusCode());
        assertEquals(3, products.size());
        JsonObject milk = findProduct(products, "DAI-02");
        assertEquals("OUT_OF_STOCK", milk.get("stockStatus").getAsString());
        assertEquals(0, milk.get("stockQuantity").getAsInt());
    }

    @Test
    void filtersByCategoryAndSearchAndSupportsBothTogether() throws Exception {
        assertEquals("VEG-01", jsonArray(request("/api/catalogue?category=VEGETABLES"))
                .get(0).getAsJsonObject().get("productId").getAsString());
        assertEquals("DAI-02", jsonArray(request("/api/catalogue?search=milk"))
                .get(0).getAsJsonObject().get("productId").getAsString());
        assertEquals(0, jsonArray(request(
                "/api/catalogue?category=FRUITS&search=milk")).size());
        assertEquals("FRU-03", jsonArray(request("/api/catalogue?search=FRU-03"))
                .get(0).getAsJsonObject().get("productId").getAsString());
    }

    @Test
    void retrievesAvailableAndUnavailableProductDetails() throws Exception {
        HttpResponse<String> available = request("/api/catalogue/VEG-01");
        HttpResponse<String> unavailable = request("/api/catalogue/DAI-02");

        assertEquals(200, available.statusCode());
        assertEquals("Carrot", jsonObject(available).get("productName").getAsString());
        assertEquals(200, unavailable.statusCode());
        assertEquals("OUT_OF_STOCK", jsonObject(unavailable)
                .get("stockStatus").getAsString());
    }

    @Test
    void returnsNotFoundForMissingProduct() throws Exception {
        HttpResponse<String> response = request("/api/catalogue/MISSING");

        assertEquals(404, response.statusCode());
        assertTrue(jsonObject(response).get("error").getAsString().contains("not found"));
    }

    @Test
    void rejectsInvalidCategoryProductIdAndQueryParameters() throws Exception {
        assertEquals(400, request("/api/catalogue?category=OTHER").statusCode());
        assertEquals(400, request("/api/catalogue?unexpected=1").statusCode());
        assertEquals(400, request("/api/catalogue?search=a&search=b").statusCode());
        assertEquals(400, request("/api/catalogue/%2E%2E").statusCode());
    }

    @Test
    void unavailableProductsAreRejectedByOrderAvailabilityCheck() throws Exception {
        K2703107ProductCatalogue catalogue = new K2703107ProductCatalogue(repository);

        assertThrows(IllegalStateException.class,
                () -> catalogue.requireAvailableForOrder("DAI-02"));
        assertThrows(IllegalStateException.class,
                () -> catalogue.requireAvailableForOrder("FRU-03"));
        assertEquals("VEG-01", catalogue.requireAvailableForOrder("VEG-01").productId());
    }

    private HttpResponse<String> request(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                URI.create(server.applicationUrl() + path.substring(1))).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static JsonArray jsonArray(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonArray();
    }

    private static JsonObject jsonObject(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static JsonObject findProduct(JsonArray products, String id) {
        return products.asList().stream()
                .map(element -> element.getAsJsonObject())
                .filter(product -> id.equals(product.get("productId").getAsString()))
                .findFirst().orElseThrow();
    }

    private static K2703107Product product(
            String id, String name, K2703107ProductCategory category,
            int quantity, K2703107StockStatus status) {
        return new K2703107Product(
                id, name, category, new BigDecimal("125.50"), quantity, status);
    }
}
