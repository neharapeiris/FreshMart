package com.freshmart.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class K2703107HttpServerTest {
    @TempDir
    Path frontendRoot;

    private K2703107HttpServer server;
    private HttpClient client;

    @BeforeEach
    void startServer() throws Exception {
        Files.createDirectories(frontendRoot.resolve("css"));
        Files.createDirectories(frontendRoot.resolve("js"));
        Files.writeString(frontendRoot.resolve("index.html"), "<main>FreshMart</main>");
        Files.writeString(frontendRoot.resolve("css/style.css"), "body { color: green; }");
        Files.writeString(frontendRoot.resolve("js/app.js"), "console.log('FreshMart');");
        server = new K2703107HttpServer(0, frontendRoot);
        server.start();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void healthEndpointReturnsJsonStatus() throws Exception {
        HttpResponse<String> response = get("/api/health");
        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .startsWith("application/json"));
        assertEquals("UP", json.get("status").getAsString());
        assertEquals("FreshMart", json.get("application").getAsString());
    }

    @Test
    void servesRootAndFrontendAssetsWithTheirContentTypes() throws Exception {
        HttpResponse<String> page = get("/");
        HttpResponse<String> css = get("/css/style.css");
        HttpResponse<String> javascript = get("/js/app.js");

        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("FreshMart"));
        assertTrue(page.headers().firstValue("Content-Type").orElse("")
                .startsWith("text/html"));
        assertTrue(css.headers().firstValue("Content-Type").orElse("")
                .startsWith("text/css"));
        assertTrue(javascript.headers().firstValue("Content-Type").orElse("")
                .startsWith("text/javascript"));
    }

    @Test
    void missingFrontendFileReturnsNotFound() throws Exception {
        HttpResponse<String> response = get("/missing.js");

        assertEquals(404, response.statusCode());
        assertTrue(response.body().contains("not found"));
    }

    @Test
    void refusesPathsOutsideFrontendRoot() throws Exception {
        HttpResponse<String> response = get("/..%2Foutside.txt");

        assertFalse(response.body().contains("private"));
        assertEquals(404, response.statusCode());
    }

    @Test
    void healthEndpointRejectsNonGetRequests() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri("/api/health"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(405, response.statusCode());
        assertEquals("GET", response.headers().firstValue("Allow").orElse(""));
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create(server.applicationUrl() + path.substring(1));
    }
}
