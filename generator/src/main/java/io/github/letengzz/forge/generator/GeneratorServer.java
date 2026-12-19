package io.github.letengzz.forge.generator;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.letengzz.forge.generator.GeneratorModel.Dep;
import io.github.letengzz.forge.generator.GeneratorModel.GenerateResult;
import io.github.letengzz.forge.generator.GeneratorModel.Options;
import io.github.letengzz.forge.generator.GeneratorModel.Plan;
import io.github.letengzz.forge.generator.GeneratorModel.Project;
import io.github.letengzz.forge.generator.GeneratorModel.RuleHit;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantLock;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lightweight embedded web UI for the generator, backed by the JDK HTTP server
 * so the shaded jar stays dependency-free. Binds to loopback only and rejects
 * cross-site browser requests: the Host header must target the local server,
 * a present Origin must be same-origin, and POST bodies must declare
 * {@code application/json}.
 *
 * <p>The page is a static single-file app that talks to JSON endpoints:
 * {@code GET /api/options} (catalog), {@code POST /api/plan} (dry-run preview)
 * and {@code POST /api/generate} (write project).</p>
 */
public final class GeneratorServer implements AutoCloseable {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final String JSON = "application/json; charset=utf-8";
    private static final int MAX_BODY_BYTES = 1_000_000;
    private static final String PAGE_RESOURCE = "web/index.html";
    private static final Set<String> LOOPBACK_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]");

    private final HttpServer server;
    private final ExecutorService executor;
    private final Options options;
    private final byte[] page;
    /** Serializes writes so two concurrent /api/generate calls cannot race on one output directory. */
    private final ReentrantLock generateLock = new ReentrantLock();

    private GeneratorServer(HttpServer server, ExecutorService executor, Options options, byte[] page) {
        this.server = server;
        this.executor = executor;
        this.options = options;
        this.page = page;
    }

    public static GeneratorServer start(Options options, int port) throws IOException {
        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
        } catch (BindException exception) {
            throw new IOException("端口 " + port + " 已被占用，请用 --port 指定其他端口", exception);
        }
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        GeneratorServer instance = new GeneratorServer(server, executor, options, loadPage());
        server.createContext("/", instance::handleIndex);
        server.createContext("/api/options", instance::handleOptions);
        server.createContext("/api/plan", instance::handlePlan);
        server.createContext("/api/generate", instance::handleGenerate);
        server.start();
        return instance;
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public URI baseUri() {
        return URI.create("http://127.0.0.1:" + port() + "/");
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }

    private static byte[] loadPage() throws IOException {
        try (InputStream in = GeneratorServer.class.getClassLoader().getResourceAsStream(PAGE_RESOURCE)) {
            if (in == null) {
                throw new IOException("页面资源缺失：" + PAGE_RESOURCE);
            }
            return in.readAllBytes();
        }
    }

    // ------------------------------------------------------------------
    // Handlers
    // ------------------------------------------------------------------

    private void handleIndex(HttpExchange exchange) throws IOException {
        if (rejectUntrusted(exchange)) {
            return;
        }
        String path = exchange.getRequestURI().getPath();
        if (!"/".equals(path) && !"/index.html".equals(path)) {
            respondJson(exchange, 404, error("未找到资源：" + path));
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            methodNotAllowed(exchange, "GET");
            return;
        }
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
                        + "img-src 'self' data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
        respond(exchange, 200, "text/html; charset=utf-8", page);
    }

    private void handleOptions(HttpExchange exchange) throws IOException {
        if (rejectUntrusted(exchange)) {
            return;
        }
        if (!isPath(exchange, "/api/options")) {
            respondJson(exchange, 404, error("未找到资源：" + exchange.getRequestURI().getPath()));
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            methodNotAllowed(exchange, "GET");
            return;
        }
        respondJson(exchange, 200, options);
    }

    private void handlePlan(HttpExchange exchange) throws IOException {
        if (rejectUntrusted(exchange)) {
            return;
        }
        if (!isPath(exchange, "/api/plan")) {
            respondJson(exchange, 404, error("未找到资源：" + exchange.getRequestURI().getPath()));
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            methodNotAllowed(exchange, "POST");
            return;
        }
        if (rejectNonJson(exchange)) {
            return;
        }
        try {
            Map<String, Object> raw = readMap(exchange);
            Map<String, Object> selection = GeneratorEngine.normalize(options, raw);
            Project project = GeneratorEngine.resolveProject(options, raw, Map.of());
            GenerateResult result = GeneratorEngine.generate(
                    project, options, selection, Path.of(project.name()), false, true);
            respondJson(exchange, result.ok() ? 200 : 400, resultMap(result));
        } catch (IllegalArgumentException exception) {
            respondJson(exchange, 400, error(exception.getMessage()));
        } catch (Exception exception) {
            logServerError(exception);
            respondJson(exchange, 500, error("服务端错误，请查看生成器控制台日志"));
        }
    }

    private void handleGenerate(HttpExchange exchange) throws IOException {
        if (rejectUntrusted(exchange)) {
            return;
        }
        if (!isPath(exchange, "/api/generate")) {
            respondJson(exchange, 404, error("未找到资源：" + exchange.getRequestURI().getPath()));
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            methodNotAllowed(exchange, "POST");
            return;
        }
        if (rejectNonJson(exchange)) {
            return;
        }
        try {
            Map<String, Object> body = readMap(exchange);
            Object rawSelection = body.get("selection");
            if (!(rawSelection instanceof Map<?, ?> selectionMap)) {
                throw new IllegalArgumentException("缺少 selection 对象");
            }
            Map<String, Object> raw = toStringMap(selectionMap);
            Map<String, Object> selection = GeneratorEngine.normalize(options, raw);
            Project project = GeneratorEngine.resolveProject(options, raw, Map.of());
            String outText = body.get("out") instanceof String text ? text.trim() : "";
            Path out = outText.isEmpty() ? Path.of(project.name()) : Path.of(outText);
            boolean force = Boolean.TRUE.equals(body.get("force"));
            GenerateResult result;
            generateLock.lock();
            try {
                result = GeneratorEngine.generate(project, options, selection, out, force, false);
            } finally {
                generateLock.unlock();
            }
            respondJson(exchange, result.ok() ? 200 : 400, resultMap(result));
        } catch (IllegalArgumentException exception) {
            respondJson(exchange, 400, error(exception.getMessage()));
        } catch (Exception exception) {
            logServerError(exception);
            respondJson(exchange, 500, error("服务端错误，请查看生成器控制台日志"));
        }
    }

    // ------------------------------------------------------------------
    // Request / response helpers
    // ------------------------------------------------------------------

    /**
     * Reject requests whose Host is not this local server or whose Origin (when
     * sent by a browser) points somewhere else. This blocks cross-site pages
     * from driving the local generator, including DNS-rebinding attempts.
     */
    private boolean rejectUntrusted(HttpExchange exchange) throws IOException {
        if (!isAllowedAuthority(exchange.getRequestHeaders().getFirst("Host"), port())) {
            respondJson(exchange, 403, error("拒绝访问：Host 不受信任"));
            return true;
        }
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && !isAllowedOrigin(origin, port())) {
            respondJson(exchange, 403, error("拒绝访问：Origin 不受信任"));
            return true;
        }
        return false;
    }

    /** POST bodies must be JSON so browsers cannot send them as a simple cross-site request. */
    private boolean rejectNonJson(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (!isJsonContentType(contentType)) {
            respondJson(exchange, 415, error("Content-Type 必须是 application/json"));
            return true;
        }
        return false;
    }

    /** Accept exactly application/json with optional parameters (charset, etc.). */
    private static boolean isJsonContentType(String contentType) {
        if (contentType == null) {
            return false;
        }
        String[] parts = contentType.split(";");
        if (!"application/json".equals(parts[0].trim().toLowerCase(Locale.ROOT))) {
            return false;
        }
        for (int i = 1; i < parts.length; i++) {
            String parameter = parts[i].trim();
            if (parameter.isEmpty()) {
                continue;
            }
            int equals = parameter.indexOf('=');
            if (equals <= 0 || equals == parameter.length() - 1) {
                return false;
            }
            String name = parameter.substring(0, equals).trim();
            if (name.isEmpty() || !name.matches("[A-Za-z0-9!#$%&'*+.^_`|~-]+")) {
                return false;
            }
        }
        return true;
    }

    private static void logServerError(Exception exception) {
        System.err.println("[forge-generator] 服务端错误：" + exception.getClass().getSimpleName()
                + (exception.getMessage() == null ? "" : " - " + exception.getMessage()));
    }

    private static boolean isAllowedOrigin(String origin, int port) {
        try {
            URI uri = URI.create(origin.trim());
            if (!"http".equalsIgnoreCase(uri.getScheme())) {
                return false;
            }
            if (uri.getRawUserInfo() != null || (uri.getPath() != null && !uri.getPath().isEmpty())) {
                return false;
            }
            return isAllowedAuthority(uri.getRawAuthority(), port);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static boolean isAllowedAuthority(String authority, int port) {
        if (authority == null || authority.isBlank()) {
            return false;
        }
        String value = authority.trim().toLowerCase(Locale.ROOT);
        String host;
        int headerPort = 80;
        if (value.startsWith("[")) {
            int end = value.indexOf(']');
            if (end < 0) {
                return false;
            }
            host = value.substring(0, end + 1);
            String rest = value.substring(end + 1);
            if (!rest.isEmpty()) {
                if (!rest.startsWith(":")) {
                    return false;
                }
                headerPort = parsePort(rest.substring(1));
            }
        } else {
            int colon = value.lastIndexOf(':');
            if (colon >= 0) {
                host = value.substring(0, colon);
                headerPort = parsePort(value.substring(colon + 1));
            } else {
                host = value;
            }
        }
        return headerPort == port && LOOPBACK_HOSTS.contains(host);
    }

    private static int parsePort(String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private static boolean isPath(HttpExchange exchange, String expected) {
        String path = exchange.getRequestURI().getPath();
        return expected.equals(path) || (expected + "/").equals(path);
    }

    private static Map<String, Object> readMap(HttpExchange exchange) throws IOException {
        byte[] bytes;
        try (InputStream in = exchange.getRequestBody()) {
            bytes = in.readNBytes(MAX_BODY_BYTES + 1);
        }
        if (bytes.length > MAX_BODY_BYTES) {
            throw new IllegalArgumentException("请求体过大");
        }
        if (bytes.length == 0) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        try {
            Object parsed = MAPPER.readValue(bytes, Map.class);
            if (!(parsed instanceof Map<?, ?> map)) {
                throw new IllegalArgumentException("请求体必须是 JSON 对象");
            }
            return toStringMap(map);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("请求体不是合法 JSON：" + exception.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> toStringMap(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ok", false);
        map.put("error", message);
        return map;
    }

    private static Map<String, Object> resultMap(GenerateResult result) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ok", result.ok());
        map.put("error", result.error());
        map.put("output", result.output() == null
                ? null : result.output().toAbsolutePath().normalize().toString());
        map.put("steps", result.steps());
        map.put("files", result.files());
        Project project = result.project();
        if (project != null) {
            Map<String, Object> coordinates = new LinkedHashMap<>();
            coordinates.put("name", project.name());
            coordinates.put("groupId", project.groupId());
            coordinates.put("package", project.basePackage());
            coordinates.put("version", project.version());
            coordinates.put("javaVersion", project.javaVersion());
            coordinates.put("springBootVersion", project.springBootVersion());
            map.put("project", coordinates);
        }
        Plan plan = result.plan();
        if (plan != null) {
            map.put("modules", plan.modules());
            map.put("foundation", plan.foundationOptions());
            map.put("appDependencies", plan.appDependencies().size());
            List<String> managed = new ArrayList<>();
            for (Dep dep : plan.managedDependencies()) {
                managed.add(dep.artifactId());
            }
            map.put("managedDependencies", managed);
            map.put("ruleHits", ruleMaps(plan.ruleHits()));
        } else {
            map.put("ruleHits", List.of());
        }
        return map;
    }

    private static List<Map<String, Object>> ruleMaps(List<RuleHit> hits) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (RuleHit hit : hits) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("level", hit.level());
            map.put("message", hit.message());
            result.add(map);
        }
        return result;
    }

    private static void methodNotAllowed(HttpExchange exchange, String allowed) throws IOException {
        exchange.getResponseHeaders().set("Allow", allowed);
        respondJson(exchange, 405, error("不支持的请求方法：" + exchange.getRequestMethod()));
    }

    private static void respondJson(HttpExchange exchange, int status, Object body) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        respond(exchange, status, JSON, MAPPER.writeValueAsBytes(body));
    }

    private static void respond(HttpExchange exchange, int status, String contentType, byte[] body)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
