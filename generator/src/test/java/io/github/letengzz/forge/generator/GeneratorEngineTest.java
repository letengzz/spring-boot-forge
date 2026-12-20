package io.github.letengzz.forge.generator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.letengzz.forge.generator.GeneratorModel.GenerateResult;
import io.github.letengzz.forge.generator.GeneratorModel.Options;
import io.github.letengzz.forge.generator.GeneratorModel.Project;
import io.github.letengzz.forge.generator.GeneratorModel.RuleHit;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GeneratorEngineTest {

    private static Options options() throws IOException {
        return GeneratorEngine.loadOptions();
    }

    private static Map<String, Object> selection(String json) throws IOException {
        return new tools.jackson.databind.json.JsonMapper().readValue(json, Map.class);
    }

    private static List<String> textFiles(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString();
                        return name.endsWith(".java") || name.endsWith(".xml")
                                || name.endsWith(".yml") || name.endsWith(".md");
                    })
                    .map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        }
    }

    private static String read(Path root, String relative) throws IOException {
        return Files.readString(root.resolve(relative));
    }

    @Test
    void normalizeAppliesDefaultsAndValidates() throws IOException {
        Options options = options();
        Map<String, Object> normalized = GeneratorEngine.normalize(options, Map.of());

        assertEquals("none", normalized.get("cache"));
        assertEquals("none", normalized.get("security"));
        assertEquals("none", normalized.get("persistence"));
        assertEquals(List.of("env-config", "cors"), normalized.get("foundation"));

        @SuppressWarnings("unchecked")
        Map<String, Object> environments = (Map<String, Object>) normalized.get("environments");
        @SuppressWarnings("unchecked")
        Map<String, Object> dev = (Map<String, Object>) environments.get("dev");
        @SuppressWarnings("unchecked")
        Map<String, Integer> ports = (Map<String, Integer>) dev.get("ports");
        assertEquals(8080, ports.get("admin-web"));
        assertEquals(8081, ports.get("mobile-api"));
        assertFalse(dev.containsKey("datasource"), "no persistence -> no datasource");

        // legacy auth field maps to security
        Map<String, Object> legacy = GeneratorEngine.normalize(options, Map.of("auth", "sa-token"));
        assertEquals("sa-token", legacy.get("security"));

        // multi-select is sorted into whitelist order and deduplicated
        Map<String, Object> multi = GeneratorEngine.normalize(options,
                Map.of("foundation", List.of("structured-logging", "cors", "cors")));
        assertEquals(List.of("cors", "structured-logging"), multi.get("foundation"));

        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options, Map.of("security", "spring-security+sa-token")));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options, Map.of("persistence", List.of("jpa"))));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options, Map.of("unknown", "x")));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options,
                        Map.of("environments", Map.of("dev", Map.of("ports", Map.of("admin-web", 70000))))));
    }

    @Test
    void normalizeRejectsMalformedStructure() throws IOException {
        Options options = options();
        // non-object sections are rejected instead of silently falling back to defaults
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options, Map.of("project", "oops")));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options, Map.of("environments", "oops")));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options, Map.of("environments", Map.of("dev", "oops"))));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options,
                        Map.of("environments", Map.of("dev", Map.of("ports", "oops")))));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options,
                        Map.of("environments", Map.of("dev",
                                Map.of("datasource", "oops")))));
        // typos in field names are rejected rather than ignored
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options, Map.of("project", Map.of("naem", "typo"))));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options,
                        Map.of("environments", Map.of("dev", Map.of("portz", 1)))));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options,
                        Map.of("environments", Map.of("dev",
                                Map.of("ports", Map.of("web", 8080))))));
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options,
                        Map.of("persistence", "jpa", "environments", Map.of("dev",
                                Map.of("datasource", Map.of("usr", "typo"))))));
        // two apps in the same environment must not share a port
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options,
                        Map.of("environments", Map.of("dev",
                                Map.of("ports", Map.of("admin-web", 18000, "mobile-api", 18000))))));
        // datasource without persistence is contradictory
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.normalize(options,
                        Map.of("environments", Map.of("dev",
                                Map.of("datasource", Map.of("url", "jdbc:h2:mem:x"))))));

        // the same port may be reused across environments (profiles are exclusive)
        Map<String, Object> sharedAcrossEnvs = GeneratorEngine.normalize(options, selection("""
                {"environments": {
                   "dev": {"ports": {"admin-web": 18000, "mobile-api": 18001}},
                   "prod": {"ports": {"admin-web": 18000, "mobile-api": 18001}}
                 }}
                """));
        assertTrue(sharedAcrossEnvs.containsKey("environments"));
    }

    @Test
    void resolveProjectDerivesPackageAndAppliesOverrides() throws IOException {
        Options options = options();
        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.resolveProject(options, Map.of("project", "oops"), Map.of()));
        Project defaults = GeneratorEngine.resolveProject(options, Map.of(), Map.of());
        assertEquals("forge", defaults.name());
        assertEquals("io.github.letengzz", defaults.groupId());
        assertEquals("io.github.letengzz.forge", defaults.basePackage());

        Project custom = GeneratorEngine.resolveProject(options, Map.of(), Map.of(
                "name", "demo-app", "groupId", "com.example"));
        assertEquals("com.example.demoapp", custom.basePackage());

        Project explicit = GeneratorEngine.resolveProject(options,
                Map.of("project", Map.of("name", "shop", "groupId", "com.acme", "package", "com.acme.shop.api")),
                Map.of("version", "1.2.3"));
        assertEquals("com.acme.shop.api", explicit.basePackage());
        assertEquals("1.2.3", explicit.version());

        assertThrows(IllegalArgumentException.class,
                () -> GeneratorEngine.resolveProject(options, Map.of(),
                        Map.of("basePackage", "9bad.package")));
    }

    @Test
    void generateFullCombination(@TempDir Path tempDir) throws IOException {
        Options options = options();
        Map<String, Object> raw = selection("""
                {
                  "cache": "redis",
                  "security": "sa-token",
                  "persistence": "jpa",
                  "foundation": ["env-config", "cors", "openapi", "structured-logging"],
                  "environments": {
                    "dev": {
                      "ports": {"admin-web": 18090, "mobile-api": 18091},
                      "datasource": {"url": "jdbc:h2:mem:devdb;DB_CLOSE_DELAY=-1",
                                      "username": "devuser", "password": "devpass"}
                    }
                  }
                }
                """);
        Map<String, Object> normalized = GeneratorEngine.normalize(options, raw);
        Project project = GeneratorEngine.resolveProject(options, raw, Map.of());
        Path out = tempDir.resolve("full");

        GenerateResult result = GeneratorEngine.generate(project, options, normalized, out, false, false);
        assertTrue(result.ok(), () -> "generation failed: " + result.error());

        String rootPom = read(out, "pom.xml");
        assertTrue(rootPom.contains("<artifactId>forge-parent</artifactId>"));
        assertTrue(rootPom.contains("<module>platform</module>"));
        assertTrue(rootPom.contains("<artifactId>cache-redis</artifactId>"));
        assertTrue(read(out, "platform/pom.xml").contains("<module>platform-auth</module>"));
        assertTrue(read(out, "integration/pom.xml").contains("<module>cache-redis</module>"));
        String appPom = read(out, "application/pom.xml");
        assertTrue(appPom.contains("<artifactId>cache-redis</artifactId>"));
        assertTrue(appPom.contains("<artifactId>platform-auth</artifactId>"));
        assertTrue(appPom.contains("<artifactId>persistence-jpa</artifactId>"));
        assertTrue(appPom.contains("<artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>"));
        assertTrue(Files.isDirectory(out.resolve("platform/platform-auth/src/main/java")));
        assertTrue(Files.isRegularFile(out.resolve(
                "integration/persistence-jpa/src/main/java/io/github/letengzz/forge/persistence/jpa/WidgetRepository.java")));

        String devYml = read(out, "application/admin-web/src/main/resources/application-dev.yml");
        assertTrue(devYml.contains("port: 18090"), devYml);
        assertTrue(devYml.contains("url: \"jdbc:h2:mem:devdb;DB_CLOSE_DELAY=-1\""), devYml);
        assertTrue(devYml.contains("username: \"devuser\""), devYml);
        assertEquals(1, devYml.split("(?m)^spring:", -1).length - 1, "only one spring block");

        String appYml = read(out, "application/admin-web/src/main/resources/application.yml");
        assertTrue(appYml.contains("port: 18090"), appYml);
        assertTrue(appYml.contains("url: \"jdbc:h2:mem:devdb;DB_CLOSE_DELAY=-1\""), appYml);
        assertTrue(appYml.contains("host: ${REDIS_HOST:localhost}"), "Spring placeholder must stay literal");
        assertTrue(appYml.contains("sa-token:"));
        assertTrue(appYml.contains("springdoc:"));
        assertTrue(appYml.contains("console: ecs"));
        assertTrue(appYml.contains("io.github.letengzz.forge: INFO"));
        assertEquals(1, appYml.split("(?m)^spring:", -1).length - 1, "only one spring block");

        assertTrue(Files.isRegularFile(out.resolve(
                "application/admin-web/src/main/java/io/github/letengzz/forge/application/admin/config/CorsConfig.java")));
        assertTrue(Files.isRegularFile(out.resolve(
                "application/admin-web/src/main/java/io/github/letengzz/forge/application/admin/config/OpenApiConfig.java")));
        assertTrue(Files.isRegularFile(out.resolve(
                "platform/platform-auth/src/main/java/io/github/letengzz/forge/satoken/SaTokenConfiguration.java")));
        assertTrue(Files.isRegularFile(out.resolve(
                "platform/platform-auth/src/main/java/io/github/letengzz/forge/satoken/SaTokenExceptionHandler.java")));
        String saTokenConfig = read(out,
                "platform/platform-auth/src/main/java/io/github/letengzz/forge/satoken/SaTokenConfiguration.java");
        assertTrue(saTokenConfig.contains("StpUtil.checkLogin()"), saTokenConfig);
        assertTrue(saTokenConfig.contains("${forge.security.enabled:true}"), saTokenConfig);
        assertTrue(Files.isRegularFile(out.resolve("generator.config.json")));
        assertTrue(read(out, "README.md").contains("`platform/platform-auth`"));
        assertTrue(read(out, "README.md").contains("Sa-Token 默认拒绝访问"));
        assertTrue(Files.isRegularFile(out.resolve("mvnw")));
        if (java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            assertTrue(Files.isExecutable(out.resolve("mvnw")), "generated mvnw must be executable");
        }
        assertTrue(Files.size(out.resolve(".mvn/wrapper/maven-wrapper.jar")) > 1024);

        String receiptText = read(out, "generator.config.json");
        assertFalse(receiptText.contains("devpass"), "receipt must not contain datasource passwords");
        assertTrue(receiptText.contains("\"password\" : \"***\"")
                || receiptText.contains("\"password\":\"***\""), receiptText);

        for (String file : textFiles(out)) {
            String text = read(out, file);
            assertFalse(text.contains("[="), "unrendered template marker in " + file);
            assertFalse(text.contains("[#"), "unrendered directive in " + file);
        }
    }

    @Test
    void generateWithCustomCoordinatesAndSecurity(@TempDir Path tempDir) throws IOException {
        Options options = options();
        Map<String, Object> raw = selection("""
                {"security": "spring-security", "persistence": "mybatis-plus", "foundation": ["cors"]}
                """);
        Map<String, Object> normalized = GeneratorEngine.normalize(options, raw);
        Project project = GeneratorEngine.resolveProject(options, raw,
                Map.of("name", "demo-app", "groupId", "com.example", "basePackage", "com.example.demoapp"));
        Path out = tempDir.resolve("custom");

        GenerateResult result = GeneratorEngine.generate(project, options, normalized, out, false, false);
        assertTrue(result.ok(), () -> "generation failed: " + result.error());

        assertTrue(read(out, "pom.xml").contains("<artifactId>demo-app-parent</artifactId>"));
        assertTrue(read(out, "application/admin-web/pom.xml")
                .contains("<mainClass>com.example.demoapp.application.admin.AdminWebApplication</mainClass>"));
        String controller = read(out,
                "application/admin-web/src/main/java/com/example/demoapp/application/admin/web/ProductController.java");
        assertTrue(controller.contains("package com.example.demoapp.application.admin.web;"));
        assertTrue(controller.contains("import com.example.demoapp.business.product.ProductService;"));
        String cors = read(out,
                "application/mobile-api/src/main/java/com/example/demoapp/application/mobile/config/CorsConfig.java");
        assertTrue(cors.contains("package com.example.demoapp.application.mobile.config;"));
        assertTrue(Files.isRegularFile(out.resolve(
                "platform/platform-security/src/main/java/com/example/demoapp/security/SecurityConfiguration.java")));
        assertTrue(Files.isRegularFile(out.resolve(
                "integration/persistence-mybatis-plus/src/main/java/com/example/demoapp/persistence/mp/WidgetMapper.java")));
        assertFalse(Files.exists(out.resolve("application/admin-web/src/main/resources/application-dev.yml")),
                "env-config was not selected");
        assertTrue(read(out, "application/admin-web/src/main/resources/application.yml").contains("datasource:"));
        assertTrue(read(out, "README.md").contains("未启用环境分层配置"));
    }

    @Test
    void customDatasourceAndPortsApplyWithoutEnvConfig(@TempDir Path tempDir) throws IOException {
        Options options = options();
        Map<String, Object> raw = selection("""
                {
                  "persistence": "jpa",
                  "foundation": [],
                  "environments": {
                    "dev": {
                      "ports": {"admin-web": 18080, "mobile-api": 18081},
                      "datasource": {"url": "jdbc:mysql://db:3306/app",
                                      "username": "appuser", "password": "apppass",
                                      "driver": "com.mysql.cj.jdbc.Driver"}
                    }
                  }
                }
                """);
        Map<String, Object> normalized = GeneratorEngine.normalize(options, raw);
        Project project = GeneratorEngine.resolveProject(options, raw, Map.of());
        Path out = tempDir.resolve("no-env-config");

        GenerateResult result = GeneratorEngine.generate(project, options, normalized, out, false, false);
        assertTrue(result.ok(), () -> "generation failed: " + result.error());

        assertFalse(Files.exists(out.resolve("application/admin-web/src/main/resources/application-dev.yml")),
                "env-config was not selected");
        String adminYml = read(out, "application/admin-web/src/main/resources/application.yml");
        assertTrue(adminYml.contains("port: 18080"), adminYml);
        assertTrue(adminYml.contains("url: \"jdbc:mysql://db:3306/app\""), adminYml);
        assertTrue(adminYml.contains("username: \"appuser\""), adminYml);
        assertTrue(adminYml.contains("driver-class-name: \"com.mysql.cj.jdbc.Driver\""), adminYml);
        String mobileYml = read(out, "application/mobile-api/src/main/resources/application.yml");
        assertTrue(mobileYml.contains("port: 18081"), mobileYml);
        assertTrue(mobileYml.contains("url: \"jdbc:mysql://db:3306/app\""), mobileYml);
        assertTrue(read(out, "README.md").contains("未启用环境分层配置"));
    }

    @Test
    void eventPortLivesInPlatformApiAndAllPackagesAreNullMarked(@TempDir Path tempDir) throws IOException {
        Options options = options();
        Map<String, Object> raw = selection("""
                {"cache": "redis", "security": "spring-security", "persistence": "jdbc",
                 "foundation": ["env-config", "cors", "openapi"]}
                """);
        Map<String, Object> normalized = GeneratorEngine.normalize(options, raw);
        Project project = GeneratorEngine.resolveProject(options, raw, Map.of());
        Path out = tempDir.resolve("events");
        GenerateResult result = GeneratorEngine.generate(project, options, normalized, out, false, false);
        assertTrue(result.ok(), () -> "generation failed: " + result.error());

        // event contracts live in platform-api; integration only holds the adapter
        assertTrue(Files.isRegularFile(out.resolve(
                "platform/platform-api/src/main/java/io/github/letengzz/forge/platform/api/DomainEvent.java")));
        assertTrue(Files.isRegularFile(out.resolve(
                "platform/platform-api/src/main/java/io/github/letengzz/forge/platform/api/EventPublisher.java")));
        assertFalse(Files.exists(out.resolve(
                "integration/message-queue/src/main/java/io/github/letengzz/forge/integration/mq/DomainEvent.java")));
        assertFalse(Files.exists(out.resolve(
                "integration/message-queue/src/main/java/io/github/letengzz/forge/integration/mq/EventPublisher.java")));
        String adapter = read(out,
                "integration/message-queue/src/main/java/io/github/letengzz/forge/integration/mq/LoggingEventPublisher.java");
        assertTrue(adapter.contains("import io.github.letengzz.forge.platform.api.DomainEvent;"), adapter);
        assertTrue(adapter.contains("import io.github.letengzz.forge.platform.api.EventPublisher;"), adapter);
        String mqPom = read(out, "integration/message-queue/pom.xml");
        assertTrue(mqPom.contains("<artifactId>platform-api</artifactId>"), mqPom);

        // every generated main source package declares @NullMarked
        for (String rel : List.of(
                "application/admin-web/src/main/java/io/github/letengzz/forge/application/admin/package-info.java",
                "application/admin-web/src/main/java/io/github/letengzz/forge/application/admin/web/package-info.java",
                "application/admin-web/src/main/java/io/github/letengzz/forge/application/admin/config/package-info.java",
                "application/mobile-api/src/main/java/io/github/letengzz/forge/application/mobile/package-info.java",
                "application/mobile-api/src/main/java/io/github/letengzz/forge/application/mobile/web/package-info.java",
                "application/mobile-api/src/main/java/io/github/letengzz/forge/application/mobile/config/package-info.java",
                "integration/third-party-api/src/main/java/io/github/letengzz/forge/integration/thirdparty/package-info.java",
                "integration/message-queue/src/main/java/io/github/letengzz/forge/integration/mq/package-info.java",
                "integration/cache-redis/src/main/java/io/github/letengzz/forge/redis/package-info.java",
                "integration/persistence-jdbc/src/main/java/io/github/letengzz/forge/persistence/jdbc/package-info.java",
                "platform/platform-security/src/main/java/io/github/letengzz/forge/security/SecurityConfiguration.java")) {
            if (rel.endsWith("SecurityConfiguration.java")) {
                assertTrue(Files.isRegularFile(out.resolve(rel)), rel);
                continue;
            }
            assertTrue(Files.isRegularFile(out.resolve(rel)), rel);
            assertTrue(read(out, rel).contains("@NullMarked"), rel);
        }
    }

    @Test
    void ruleHitsOnlyWhenSaTokenWithoutRedis() throws IOException {
        Options options = options();

        List<RuleHit> withoutRedis = GeneratorEngine.ruleHits(options,
                GeneratorEngine.normalize(options, Map.of("security", "sa-token")));
        assertEquals(1, withoutRedis.size());
        assertTrue(withoutRedis.getFirst().message().contains("Redis"));

        List<RuleHit> withRedis = GeneratorEngine.ruleHits(options,
                GeneratorEngine.normalize(options, Map.of("security", "sa-token", "cache", "redis")));
        assertTrue(withRedis.isEmpty(), "redis already selected -> no advisory");

        List<RuleHit> noSecurity = GeneratorEngine.ruleHits(options,
                GeneratorEngine.normalize(options, Map.of()));
        assertTrue(noSecurity.isEmpty());
    }

    @Test
    void nonEmptyOutputRequiresForceAndDryRunWritesNothing(@TempDir Path tempDir) throws IOException {
        Options options = options();
        Map<String, Object> normalized = GeneratorEngine.normalize(options, Map.of());
        Project project = GeneratorEngine.resolveProject(options, Map.of(), Map.of());
        Path out = tempDir.resolve("target");
        Files.createDirectories(out);
        Files.writeString(out.resolve("keep.txt"), "existing");

        GenerateResult blocked = GeneratorEngine.generate(project, options, normalized, out, false, false);
        assertFalse(blocked.ok());
        assertTrue(blocked.error().contains("非空"));

        GenerateResult forced = GeneratorEngine.generate(project, options, normalized, out, true, false);
        assertTrue(forced.ok(), () -> "forced generation failed: " + forced.error());
        assertTrue(Files.isRegularFile(out.resolve("pom.xml")));

        Path dry = tempDir.resolve("dry");
        GenerateResult preview = GeneratorEngine.generate(project, options, normalized, dry, false, true);
        assertTrue(preview.ok());
        assertFalse(Files.exists(dry), "dry run must not create the output directory");
        assertFalse(preview.files().isEmpty());
        assertTrue(preview.files().contains("pom.xml"));
    }

    @Test
    void forceCleansStaleGeneratedFiles(@TempDir Path tempDir) throws IOException {
        Options options = options();
        Map<String, Object> full = selection("""
                {"cache": "redis", "security": "sa-token", "persistence": "jpa",
                 "foundation": ["env-config", "cors"]}
                """);
        Map<String, Object> minimal = selection("""
                {"cache": "none", "security": "none", "persistence": "none", "foundation": []}
                """);
        Project project = GeneratorEngine.resolveProject(options, full, Map.of());
        Map<String, Object> fullNormalized = GeneratorEngine.normalize(options, full);
        Map<String, Object> minimalNormalized = GeneratorEngine.normalize(options, minimal);

        Path out = tempDir.resolve("regen");
        GenerateResult first = GeneratorEngine.generate(project, options, fullNormalized, out, false, false);
        assertTrue(first.ok(), () -> "first generation failed: " + first.error());
        Files.writeString(out.resolve("notes.txt"), "keep me");

        GenerateResult second = GeneratorEngine.generate(project, options, minimalNormalized, out, true, false);
        assertTrue(second.ok(), () -> "regeneration failed: " + second.error());
        assertTrue(second.steps().stream().anyMatch(step -> step.contains("清理")), second.steps().toString());

        assertFalse(Files.exists(out.resolve("integration/cache-redis")), "stale module dir removed");
        assertFalse(Files.exists(out.resolve("integration/persistence-jpa")), "stale module dir removed");
        assertFalse(Files.exists(out.resolve("platform/platform-auth")), "stale module dir removed");
        assertFalse(Files.exists(out.resolve("application/admin-web/src/main/resources/application-dev.yml")));
        assertFalse(Files.exists(out.resolve("application/admin-web/src/main/resources/application-prod.yml")));
        assertTrue(Files.isRegularFile(out.resolve("notes.txt")), "unrelated file preserved");
        assertTrue(Files.isRegularFile(out.resolve("pom.xml")));
        assertFalse(read(out, "integration/pom.xml").contains("cache-redis"));

        Map<?, ?> receipt = new tools.jackson.databind.json.JsonMapper()
                .readValue(read(out, "generator.config.json"), Map.class);
        assertTrue(receipt.get("files") instanceof List<?>, "receipt records generated files");
        List<?> files = (List<?>) receipt.get("files");
        assertFalse(files.contains("integration/cache-redis/pom.xml"));

        // old receipts without a files list fall back to generator-owned roots
        Path legacy = tempDir.resolve("legacy");
        assertTrue(GeneratorEngine.generate(project, options, fullNormalized, legacy, false, false).ok());
        tools.jackson.databind.json.JsonMapper mapper = new tools.jackson.databind.json.JsonMapper();
        Map<String, Object> legacyReceipt = mapper.readValue(read(legacy, "generator.config.json"), Map.class);
        legacyReceipt.remove("files");
        Files.writeString(legacy.resolve("generator.config.json"), mapper.writeValueAsString(legacyReceipt));

        GenerateResult legacyRegen = GeneratorEngine.generate(project, options, minimalNormalized, legacy, true, false);
        assertTrue(legacyRegen.ok(), () -> "legacy regeneration failed: " + legacyRegen.error());
        assertFalse(Files.exists(legacy.resolve("integration/cache-redis")));
        assertFalse(Files.exists(legacy.resolve("application/admin-web/src/main/resources/application-dev.yml")));
        assertTrue(Files.isRegularFile(legacy.resolve("pom.xml")));
    }

    @Test
    void forgedReceiptsAndSymlinksCannotDeleteOutsideFiles(@TempDir Path tempDir) throws IOException {
        Options options = options();
        Map<String, Object> raw = selection("{\"foundation\":[]}");
        Map<String, Object> normalized = GeneratorEngine.normalize(options, raw);
        Project project = GeneratorEngine.resolveProject(options, raw, Map.of());
        Path out = tempDir.resolve("safe");
        assertTrue(GeneratorEngine.generate(project, options, normalized, out, false, false).ok());

        Path userFile = out.resolve("platform/platform-api/USER_NOTES.md");
        Files.writeString(userFile, "keep");
        Path outside = tempDir.resolve("outside");
        Files.createDirectories(outside);
        Path outsideFile = outside.resolve("pom.xml");
        Files.writeString(outsideFile, "important");
        Files.createDirectories(out.resolve("integration"));
        Path link = out.resolve("integration/cache-redis");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | IOException exception) {
            return;
        }
        tools.jackson.databind.json.JsonMapper mapper = new tools.jackson.databind.json.JsonMapper();
        Map<String, Object> receipt = mapper.readValue(read(out, "generator.config.json"), Map.class);
        receipt.put("files", List.of("platform/platform-api/USER_NOTES.md",
                "integration/cache-redis/pom.xml"));
        Files.writeString(out.resolve("generator.config.json"), mapper.writeValueAsString(receipt));

        GenerateResult regenerated = GeneratorEngine.generate(project, options, normalized, out, true, false);
        assertTrue(regenerated.ok(), () -> "regeneration failed: " + regenerated.error());
        assertTrue(Files.isRegularFile(userFile), "unknown path from forged receipt must be ignored");
        assertTrue(Files.isRegularFile(outsideFile), "symlink target must never be deleted");

        receipt.put("generator", "other-tool");
        receipt.put("files", List.of("platform/platform-api/USER_NOTES.md"));
        Files.writeString(out.resolve("generator.config.json"), mapper.writeValueAsString(receipt));
        assertTrue(GeneratorEngine.generate(project, options, normalized, out, true, false).ok());
        assertTrue(Files.isRegularFile(userFile), "untrusted receipt must not delete files");
    }

    @Test
    void cliRejectsConflictingOrDanglingFlags() throws IOException {
        for (String[] args : List.of(
                new String[] {"--web", "--interactive"},
                new String[] {"--interactive", "--web"},
                new String[] {"--no-open"},
                new String[] {"--no-open", "--defaults"})) {
            ByteArrayOutputStream err = new ByteArrayOutputStream();
            int code = GeneratorCli.run(args,
                    new BufferedReader(new StringReader("")),
                    new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                    new PrintStream(err, true, StandardCharsets.UTF_8));
            assertEquals(1, code, String.join(" ", args));
            assertTrue(err.toString(StandardCharsets.UTF_8).contains("错误"), err.toString(StandardCharsets.UTF_8));
        }
    }

    @Test
    void cliSupportsListSelectionFileAndInteractiveInput(@TempDir Path tempDir) throws IOException {
        String list = captureRun(new String[] {"--list"}, "");
        assertTrue(list.contains("候选清单"));

        String help = captureRun(new String[] {"--help"}, "");
        assertTrue(help.contains("--web"));
        assertTrue(help.contains("--port"));

        Path selectionFile = tempDir.resolve("sel.json");
        Files.writeString(selectionFile, "{\"cache\":\"redis\",\"foundation\":[\"cors\"]}");
        Path out = tempDir.resolve("cli-out");
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = GeneratorCli.run(
                new String[] {"--selection", selectionFile.toString(), "--out", out.toString()},
                new BufferedReader(new StringReader("")),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(0, code, err.toString(StandardCharsets.UTF_8));
        assertTrue(Files.isRegularFile(out.resolve("pom.xml")));
        assertTrue(Files.isDirectory(out.resolve("integration/cache-redis")));

        // interactive: accept defaults everywhere, answer "n" to customization
        String answers = "\n\n\n\n\n\n\nn\n";
        Path interactiveOut = tempDir.resolve("interactive-out");
        ByteArrayOutputStream interactiveErr = new ByteArrayOutputStream();
        int interactiveCode = GeneratorCli.run(
                new String[] {"--out", interactiveOut.toString()},
                new BufferedReader(new StringReader(answers)),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(interactiveErr, true, StandardCharsets.UTF_8));
        assertEquals(0, interactiveCode, interactiveErr.toString(StandardCharsets.UTF_8));
        assertTrue(Files.isRegularFile(interactiveOut.resolve("application/admin-web/src/main/resources/application-dev.yml")));
        assertTrue(Files.isRegularFile(interactiveOut.resolve(
                "application/mobile-api/src/main/java/io/github/letengzz/forge/application/mobile/config/CorsConfig.java")));

        // invalid selection file value -> exit code 1 with readable error
        Path bad = tempDir.resolve("bad.json");
        Files.writeString(bad, "{\"security\":\"both\"}");
        ByteArrayOutputStream badErr = new ByteArrayOutputStream();
        int badCode = GeneratorCli.run(
                new String[] {"--selection", bad.toString(), "--out", tempDir.resolve("bad-out").toString()},
                new BufferedReader(new StringReader("")),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(badErr, true, StandardCharsets.UTF_8));
        assertEquals(1, badCode);
        assertTrue(badErr.toString(StandardCharsets.UTF_8).contains("非法"));

        // mutually exclusive input modes are rejected instead of silently preferring one
        ByteArrayOutputStream conflictErr = new ByteArrayOutputStream();
        int conflictCode = GeneratorCli.run(
                new String[] {"--selection", selectionFile.toString(), "--defaults",
                        "--out", tempDir.resolve("conflict-out").toString()},
                new BufferedReader(new StringReader("")),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(conflictErr, true, StandardCharsets.UTF_8));
        assertEquals(1, conflictCode);
        assertTrue(conflictErr.toString(StandardCharsets.UTF_8).contains("不能同时使用"));
        assertFalse(Files.exists(tempDir.resolve("conflict-out")));

        // malformed structure in a selection file fails with a readable message
        Path malformed = tempDir.resolve("malformed.json");
        Files.writeString(malformed, "{\"environments\":{\"dev\":{\"ports\":{\"admin-web\":18000,\"mobile-api\":18000}}}}");
        ByteArrayOutputStream malformedErr = new ByteArrayOutputStream();
        int malformedCode = GeneratorCli.run(
                new String[] {"--selection", malformed.toString(), "--out", tempDir.resolve("malformed-out").toString()},
                new BufferedReader(new StringReader("")),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(malformedErr, true, StandardCharsets.UTF_8));
        assertEquals(1, malformedCode);
        assertTrue(malformedErr.toString(StandardCharsets.UTF_8).contains("端口冲突"));
    }

    private static String captureRun(String[] args, String input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = GeneratorCli.run(args,
                new BufferedReader(new StringReader(input)),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        assertEquals(0, code);
        return out.toString(StandardCharsets.UTF_8);
    }
}
