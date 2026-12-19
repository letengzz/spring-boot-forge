package io.github.letengzz.forge.generator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.letengzz.forge.generator.GeneratorModel.Options;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
