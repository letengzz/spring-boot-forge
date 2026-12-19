package io.github.letengzz.forge.generator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.letengzz.forge.generator.GeneratorModel.Options;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class GeneratorServerTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    private static HttpResponse<String> get(URI uri) throws Exception {
        return CLIENT.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(URI uri, String body) throws Exception {
        return CLIENT.send(HttpRequest.newBuilder(uri)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(URI uri, String contentType, String origin, String body)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (origin != null) {
            builder.header("Origin", origin);
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static int rawStatus(int port, String request) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            String response = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return Integer.parseInt(response.split(" ", 3)[1]);
        }
    }

    @Test
    void rejectsCrossSiteRequestsAndNonJsonBodies(@TempDir Path tempDir) throws Exception {
        Options options = GeneratorEngine.loadOptions();
        try (GeneratorServer server = GeneratorServer.start(options, 0)) {
            URI base = server.baseUri();
            String selection = "{\"foundation\":[]}";

            // browsers cannot send application/json cross-site without a preflight
            HttpResponse<String> plain = post(base.resolve("/api/plan"), "text/plain", null, selection);
            assertEquals(415, plain.statusCode(), plain.body());
            assertTrue(plain.body().contains("\"ok\":false"));

            // prefix lookalikes such as application/jsonp are not JSON either
            HttpResponse<String> jsonp = post(base.resolve("/api/plan"), "application/jsonp", null, selection);
            assertEquals(415, jsonp.statusCode(), jsonp.body());

            // JSON with legal charset parameter is accepted
            HttpResponse<String> charset = post(base.resolve("/api/plan"),
                    "application/json; charset=utf-8", null, selection);
            assertEquals(200, charset.statusCode(), charset.body());

            // same-origin browser requests pass
            String origin = base.toString().replaceAll("/$", "");
            assertEquals(200, post(base.resolve("/api/plan"), "application/json", origin, selection).statusCode());

            // foreign Origin is rejected, even with a JSON content type
            HttpResponse<String> foreign = post(base.resolve("/api/generate"),
                    "application/json", "https://evil.example",
                    "{\"selection\":{\"foundation\":[]},\"out\":\"" + tempDir.resolve("evil") + "\"}");
            assertEquals(403, foreign.statusCode(), foreign.body());
            assertFalse(Files.exists(tempDir.resolve("evil")));

            // forged Host header (DNS rebinding) is rejected
            assertEquals(403, rawStatus(server.port(),
                    "GET /api/options HTTP/1.1\r\nHost: evil.example\r\nConnection: close\r\n\r\n"));

            // security headers are present
            HttpResponse<String> page = get(base);
            assertEquals("nosniff", page.headers().firstValue("X-Content-Type-Options").orElse(""));
            assertEquals("DENY", page.headers().firstValue("X-Frame-Options").orElse(""));
            assertEquals("no-referrer", page.headers().firstValue("Referrer-Policy").orElse(""));
            assertTrue(page.headers().firstValue("Content-Security-Policy").orElse("")
                    .contains("frame-ancestors 'none'"));
        }
    }

    @Test
    void servesPageCatalogPlanAndGenerate(@TempDir Path tempDir) throws Exception {
        Options options = GeneratorEngine.loadOptions();
        try (GeneratorServer server = GeneratorServer.start(options, 0)) {
            URI base = server.baseUri();

            HttpResponse<String> page = get(base);
            assertEquals(200, page.statusCode());
            assertTrue(page.headers().firstValue("Content-Type").orElse("").contains("text/html"));
            assertTrue(page.body().contains("forge-generator"));
            assertTrue(page.body().contains("/api/options"));

            HttpResponse<String> catalog = get(base.resolve("/api/options"));
            assertEquals(200, catalog.statusCode());
            assertTrue(catalog.body().contains("\"groups\""));
            assertTrue(catalog.body().contains("\"persistence\""));
            assertTrue(catalog.body().contains("\"databaseDefaults\""));

            String selection = """
                    {"project":{"name":"web-demo","groupId":"com.example"},
                     "cache":"redis","security":"sa-token","persistence":"jpa",
                     "foundation":["env-config","cors"]}
                    """;
            HttpResponse<String> plan = post(base.resolve("/api/plan"), selection);
            assertEquals(200, plan.statusCode(), plan.body());
            assertTrue(plan.body().contains("\"ok\":true"));
            assertTrue(plan.body().contains("integration/cache-redis"));
            assertTrue(plan.body().contains("web-demo"));

            // sa-token without redis -> advisory rule hit
            HttpResponse<String> advisory = post(base.resolve("/api/plan"), "{\"security\":\"sa-token\"}");
            assertEquals(200, advisory.statusCode(), advisory.body());
            assertTrue(advisory.body().contains("sa-token-redis"));

            Path out = tempDir.resolve("web-out");
            Map<String, Object> generateBody = Map.of(
                    "selection", MAPPER.readValue(selection, Map.class),
                    "out", out.toString(),
                    "force", false);
            String generateJson = MAPPER.writeValueAsString(generateBody);
            HttpResponse<String> generated = post(base.resolve("/api/generate"), generateJson);
            assertEquals(200, generated.statusCode(), generated.body());
            assertTrue(generated.body().contains("\"ok\":true"));
            assertTrue(Files.isRegularFile(out.resolve("pom.xml")));
            assertTrue(Files.isDirectory(out.resolve("integration/cache-redis")));
            assertTrue(Files.isRegularFile(out.resolve("generator.config.json")));

            // non-empty output without force is rejected
            HttpResponse<String> blocked = post(base.resolve("/api/generate"), generateJson);
            assertEquals(400, blocked.statusCode(), blocked.body());
            assertTrue(blocked.body().contains("非空"));

            // invalid selection -> 400 with readable error
            HttpResponse<String> invalid = post(base.resolve("/api/plan"), "{\"security\":\"both\"}");
            assertEquals(400, invalid.statusCode());
            assertTrue(invalid.body().contains("\"ok\":false"));
            assertTrue(invalid.body().contains("非法"));

            // unknown endpoint / wrong method
            assertEquals(404, get(base.resolve("/api/nope")).statusCode());
            assertEquals(405, post(base.resolve("/api/options"), "{}").statusCode());
        }
    }
}
