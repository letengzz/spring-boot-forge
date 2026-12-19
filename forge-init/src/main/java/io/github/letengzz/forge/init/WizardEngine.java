package io.github.letengzz.forge.init;

import static io.github.letengzz.forge.init.MarkerRewriter.xmlBegin;
import static io.github.letengzz.forge.init.MarkerRewriter.xmlEnd;
import static io.github.letengzz.forge.init.MarkerRewriter.yamlBegin;
import static io.github.letengzz.forge.init.MarkerRewriter.yamlEnd;

import io.github.letengzz.forge.init.WizardModel.DataSource;
import io.github.letengzz.forge.init.WizardModel.Dep;
import io.github.letengzz.forge.init.WizardModel.Group;
import io.github.letengzz.forge.init.WizardModel.InitResult;
import io.github.letengzz.forge.init.WizardModel.Option;
import io.github.letengzz.forge.init.WizardModel.Options;
import io.github.letengzz.forge.init.WizardModel.Plan;
import io.github.letengzz.forge.init.WizardModel.Receipt;
import io.github.letengzz.forge.init.WizardModel.Rule;
import io.github.letengzz.forge.init.WizardModel.RuleHit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bootstrap engine. The plan is a pure function of (options, selection); the
 * five-stage pipeline only writes after the plan is complete and validated.
 *
 * Modules are addressed by layered paths such as integration/cache-redis,
 * which carry both the drop location and the owning group POM.
 */
public final class WizardEngine {

    public static final String GROUP_ID = "io.github.letengzz";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());

    /** Fixed four-layer aggregators plus the retained engine; wizard is removed on init. */
    private static final List<String> BASE_MODULES =
            List.of("platform", "business", "integration", "application", "forge-init");

    /** Optional modules may only attach to these two groups (candidate whitelist). */
    private static final Map<String, String> GROUP_POMS =
            Map.of("platform", "platform/pom.xml", "integration", "integration/pom.xml");

    /** Module configuration is applied to every delivery application. */
    private static final List<String> APP_CONFIGS = List.of(
            "application/admin-web/src/main/resources/application.yml",
            "application/mobile-api/src/main/resources/application.yml");

    private static final String APP_POM = "application/pom.xml";

    private WizardEngine() {
    }

    public static Options loadOptions(Path root) throws IOException {
        Path file = root.resolve("forge-init/options.json");
        if (!Files.isRegularFile(file)) {
            throw new IOException("候选清单不存在：" + file);
        }
        return MAPPER.readValue(Files.readString(file), Options.class);
    }

    /** L1 + L2: shape validation against the candidate whitelist, then defaults and stable ordering. */
    public static Map<String, Object> normalize(Options options, Map<String, Object> raw) {
        Map<String, Group> index = new LinkedHashMap<>();
        for (Group group : options.groups()) {
            index.put(group.key(), group);
        }
        if (raw != null) {
            for (String key : raw.keySet()) {
                if (!index.containsKey(key) && !"auth".equals(key) && !"environments".equals(key)) {
                    throw new IllegalArgumentException("未知分组：" + key);
                }
            }
        }

        // Old selection files had a separate "auth" group. Keep them importable
        // by treating "auth" as an alias of "security"; an explicit non-none
        // "security" choice always wins.
        Object security = raw == null ? null : raw.get("security");
        Object legacyAuth = raw == null ? null : raw.get("auth");
        if (legacyAuth instanceof String value && !"none".equals(value)
                && (security == null || "none".equals(security))) {
            security = value;
        }

        Map<String, Object> out = new LinkedHashMap<>();
        for (Group group : options.groups()) {
            Set<String> allowed = new LinkedHashSet<>();
            for (Option option : group.options()) {
                allowed.add(option.value());
            }
            Object provided = "security".equals(group.key())
                    ? security
                    : (raw == null ? null : raw.get(group.key()));
            Object value = provided == null ? group.defaultValue() : provided;

            if (group.multiple()) {
                if (!(value instanceof List<?> list)) {
                    throw new IllegalArgumentException(group.key() + " 是多选组，必须是字符串数组");
                }
                List<String> ordered = new ArrayList<>();
                for (Object item : list) {
                    if (!(item instanceof String str) || !allowed.contains(str)) {
                        throw new IllegalArgumentException(group.key() + " 的值非法：" + item);
                    }
                    if (!ordered.contains(str)) {
                        ordered.add(str);
                    }
                }
                ordered.sort(Comparator.comparingInt(v -> {
                    int i = 0;
                    for (String candidate : allowed) {
                        if (candidate.equals(v)) {
                            return i;
                        }
                        i++;
                    }
                    return allowed.size();
                }));
                out.put(group.key(), ordered);
            } else {
                if (value instanceof List<?>) {
                    throw new IllegalArgumentException(group.key() + " 是单选组，不接受数组");
                }
                if (!(value instanceof String str) || !allowed.contains(str)) {
                    throw new IllegalArgumentException(group.key() + " 的值非法：" + value);
                }
                out.put(group.key(), str);
            }
        }
        out.put("environments",
                normalizeEnvironments(options, out, raw == null ? null : raw.get("environments")));
        return out;
    }

    /** Per-environment ports and optional datasource; old selections get defaults. */
    private static Map<String, Object> normalizeEnvironments(
            Options options, Map<String, Object> selection, Object raw) {
        Map<?, ?> envs = raw instanceof Map<?, ?> map ? map : Map.of();
        for (Object key : envs.keySet()) {
            if (!(key instanceof String name) || !(name.equals("dev") || name.equals("prod"))) {
                throw new IllegalArgumentException("未知环境：" + key);
            }
        }
        DataSource defaults = options.databaseDefaults() == null
                ? new DataSource("jdbc:h2:mem:forge;DB_CLOSE_DELAY=-1", "sa", "", "org.h2.Driver")
                : options.databaseDefaults();
        boolean hasDatabase = !"none".equals(selection.get("persistence"));

        Map<String, Object> result = new LinkedHashMap<>();
        for (String env : List.of("dev", "prod")) {
            Map<?, ?> envMap = envs.get(env) instanceof Map<?, ?> map ? map : Map.of();
            Map<?, ?> portsRaw = envMap.get("ports") instanceof Map<?, ?> map ? map : Map.of();
            Map<String, Integer> fallbackPorts = options.environmentDefaults() == null
                    ? Map.of() : options.environmentDefaults().getOrDefault(env, Map.of());

            Map<String, Integer> ports = new LinkedHashMap<>();
            for (String app : List.of("admin-web", "mobile-api")) {
                Object value = portsRaw.get(app);
                if (value == null) {
                    ports.put(app, fallbackPorts.getOrDefault(app, "admin-web".equals(app) ? 8080 : 8081));
                } else {
                    if (!(value instanceof Integer port) || port < 1 || port > 65535) {
                        throw new IllegalArgumentException(env + "." + app + " 端口非法：" + value);
                    }
                    ports.put(app, port);
                }
            }

            Map<String, Object> envOut = new LinkedHashMap<>();
            envOut.put("ports", ports);
            if (hasDatabase) {
                Map<?, ?> dbRaw = envMap.get("datasource") instanceof Map<?, ?> map ? map : Map.of();
                Map<String, String> database = new LinkedHashMap<>();
                database.put("url", stringValue(dbRaw.get("url"), defaults.url()));
                database.put("username", stringValue(dbRaw.get("username"), defaults.username()));
                database.put("password", stringValue(dbRaw.get("password"), defaults.password()));
                database.put("driver", stringValue(dbRaw.get("driver"), defaults.driver()));
                envOut.put("datasource", database);
            }
            result.put(env, envOut);
        }
        return result;
    }

    private static String stringValue(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof String str)) {
            throw new IllegalArgumentException("配置值必须是字符串：" + value);
        }
        return str;
    }

    private static List<Option> picked(Options options, Map<String, Object> selection) {
        List<Option> result = new ArrayList<>();
        for (Group group : options.groups()) {
            Object raw = selection.get(group.key());
            List<Object> values = raw instanceof List<?> list
                    ? new ArrayList<>(list)
                    : List.of(raw);
            for (Object value : values) {
                for (Option option : group.options()) {
                    if (option.value().equals(value)) {
                        result.add(option);
                        break;
                    }
                }
            }
        }
        return result;
    }

    /** Last path segment of a layered module path: integration/cache-redis -> cache-redis. */
    private static String artifactOf(String modulePath) {
        int slash = modulePath.lastIndexOf('/');
        return slash < 0 ? modulePath : modulePath.substring(slash + 1);
    }

    private static String groupOf(String modulePath) {
        int slash = modulePath.indexOf('/');
        return slash < 0 ? "" : modulePath.substring(0, slash);
    }

    /** L3: rule matching. Hits are advisory; block-level hits are rejected by the caller. */
    public static List<RuleHit> ruleHits(Options options, Map<String, Object> selection) {
        List<RuleHit> hits = new ArrayList<>();
        for (Rule rule : options.rules()) {
            boolean matched = true;
            for (Map.Entry<String, String> condition : rule.when().entrySet()) {
                Object actual = selection.get(condition.getKey());
                boolean ok = actual instanceof List<?> list
                        ? list.contains(condition.getValue())
                        : condition.getValue().equals(actual);
                if (!ok) {
                    matched = false;
                    break;
                }
            }
            if (matched) {
                hits.add(new RuleHit(rule.level(), rule.message()));
            }
        }
        return hits;
    }

    /** Build the complete change plan without touching the filesystem. */
    public static Plan plan(Options options, Map<String, Object> selection) {
        List<Option> chosen = picked(options, selection);
        List<String> modules = new ArrayList<>();
        List<Dep> managed = new ArrayList<>();
        List<Dep> appDeps = new ArrayList<>();
        List<String> configBlocks = new ArrayList<>();
        List<String> templateFiles = new ArrayList<>();

        for (Option option : chosen) {
            if (option.module() != null && !modules.contains(option.module())) {
                modules.add(option.module());
                String artifact = artifactOf(option.module());
                managed.add(new Dep(GROUP_ID, artifact, "${project.version}", null));
                appDeps.add(new Dep("${project.groupId}", artifact, null, null));
            }
            appDeps.addAll(option.safeAppDeps());
            templateFiles.addAll(option.safeFiles());
            if (option.config() != null && !option.config().isBlank()) {
                configBlocks.add(option.config());
            }
        }

        StringBuilder config = new StringBuilder();
        for (String block : configBlocks) {
            config.append("---\n").append(block).append('\n');
        }
        Map<String, String> envFragments = renderEnvFragments(selection);
        return new Plan(
                List.copyOf(modules),
                List.copyOf(managed),
                List.copyOf(appDeps),
                config.toString(),
                envFragments,
                List.copyOf(modules),
                List.copyOf(templateFiles),
                ruleHits(options, selection));
    }

    /** Per-app dev/prod overrides, written only when env-config is selected. */
    private static Map<String, String> renderEnvFragments(Map<String, Object> selection) {
        Map<String, String> fragments = new LinkedHashMap<>();
        boolean envConfig = selection.get("foundation") instanceof List<?> list && list.contains("env-config");
        if (!envConfig || !(selection.get("environments") instanceof Map<?, ?> envs)) {
            return fragments;
        }
        for (String env : List.of("dev", "prod")) {
            if (!(envs.get(env) instanceof Map<?, ?> envMap)) {
                continue;
            }
            Map<?, ?> ports = envMap.get("ports") instanceof Map<?, ?> map ? map : Map.of();
            Map<?, ?> database = envMap.get("datasource") instanceof Map<?, ?> map ? map : null;
            for (String app : List.of("admin-web", "mobile-api")) {
                StringBuilder yaml = new StringBuilder();
                Object port = ports.get(app);
                if (port != null) {
                    yaml.append("server:\n  port: ").append(port).append('\n');
                }
                yaml.append("spring:\n  application:\n    name: ")
                        .append(app).append("dev".equals(env) ? "-dev" : "").append('\n');
                if (database != null) {
                    yaml.append("  datasource:\n")
                            .append("    url: ").append(database.get("url")).append('\n')
                            .append("    username: ").append(database.get("username")).append('\n')
                            .append("    password: ").append(database.get("password")).append('\n')
                            .append("    driver-class-name: ").append(database.get("driver")).append('\n');
                }
                String path = "application/" + app + "/src/main/resources/application-" + env + ".yml";
                fragments.put(path, yaml.toString().stripTrailing());
            }
        }
        return fragments;
    }

    private static String renderBaseModules() {
        StringBuilder sb = new StringBuilder("<modules>");
        for (String module : BASE_MODULES) {
            sb.append("\n  <module>").append(module).append("</module>");
        }
        return sb.append("\n</modules>").toString();
    }

    /** Child module names for one group's TEMPLATE:GROUP_MODULES section. */
    private static String renderGroupModules(List<String> modules, String group) {
        StringBuilder sb = new StringBuilder();
        List<String> children = modules.stream()
                .filter(module -> group.equals(groupOf(module)))
                .map(WizardEngine::artifactOf)
                .toList();
        for (String child : children) {
            sb.append("<module>").append(child).append("</module>");
            if (child != children.get(children.size() - 1)) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static String renderDependencies(List<Dep> deps, boolean includeVersion) {
        if (deps.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Dep dep : deps) {
            sb.append("<dependency>\n");
            sb.append("  <groupId>").append(dep.groupId()).append("</groupId>\n");
            sb.append("  <artifactId>").append(dep.artifactId()).append("</artifactId>\n");
            if (includeVersion && dep.version() != null) {
                sb.append("  <version>").append(dep.version()).append("</version>\n");
            }
            if (dep.scope() != null) {
                sb.append("  <scope>").append(dep.scope()).append("</scope>\n");
            }
            sb.append("</dependency>");
            if (dep != deps.get(deps.size() - 1)) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static String renderConfig(String fragment) {
        return fragment.isEmpty() ? "# 未选中任何带配置的模块" : fragment.stripTrailing();
    }

    /** Stage 2: full copy of the project, excluding build output and VCS data. */
    public static Path snapshot(Path root) throws IOException {
        Path backups = root.resolve(".init-backup");
        Files.createDirectories(backups);
        Path target = backups.resolve(STAMP.format(Instant.now()));
        Predicate<Path> excluded = path -> {
            String name = path.getFileName().toString();
            return name.equals(".git") || name.equals("target") || name.equals(".init-backup");
        };
        try (var stream = Files.walk(root)) {
            for (Path source : stream.filter(p -> !p.equals(root)).filter(p -> !excluded.test(p)).toList()) {
                if (excluded.test(source.getParent())) {
                    continue;
                }
                Path destination = target.resolve(root.relativize(source));
                if (Files.isDirectory(source)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(source, destination);
                }
            }
        }
        return target;
    }

    /** Stage 4: apply the plan to disk. */
    public static InitResult initialize(Path root, Options options, Map<String, Object> selection, boolean dryRun) {
        try {
            Plan plan = plan(options, selection);
            List<String> steps = new ArrayList<>();
            if (dryRun) {
                steps.add("[预演] 模块：" + plan.modules());
                steps.add("[预演] 应用依赖：" + plan.appDependencies().size() + " 项");
                steps.add("[预演] 模板文件：" + plan.templateFiles().size() + " 个");
                steps.add("[预演] 环境配置：" + plan.envFragments().size() + " 个文件");
                steps.add("[预演] 规则提示：" + plan.ruleHits().size() + " 条");
                steps.add("[预演] 不写入任何文件");
                return new InitResult(true, plan, steps, null);
            }
            if (Files.exists(root.resolve("template.init.lock"))) {
                return new InitResult(false, plan, steps, "已初始化（template.init.lock 存在）。如需重来请先回滚。");
            }

            Path snap = snapshot(root);
            steps.add("快照 → " + root.relativize(snap));

            Path parentPom = root.resolve("pom.xml");
            String parentText = Files.readString(parentPom);
            parentText = MarkerRewriter.rewrite(parentText,
                    xmlBegin("MODULES"), xmlEnd("MODULES"), renderBaseModules());
            parentText = MarkerRewriter.rewrite(parentText,
                    xmlBegin("DEPENDENCIES"), xmlEnd("DEPENDENCIES"),
                    renderDependencies(plan.managedDependencies(), true));
            Files.writeString(parentPom, parentText);
            steps.add("改写父 POM：四层聚合区间与依赖管理");

            for (Map.Entry<String, String> entry : GROUP_POMS.entrySet()) {
                Path groupPom = root.resolve(entry.getValue());
                String text = Files.readString(groupPom);
                text = MarkerRewriter.rewrite(text,
                        xmlBegin("GROUP_MODULES"), xmlEnd("GROUP_MODULES"),
                        renderGroupModules(plan.modules(), entry.getKey()));
                Files.writeString(groupPom, text);
                steps.add("改写分组 POM：" + entry.getValue() + " 的可选模块区间");
            }

            Path appPom = root.resolve(APP_POM);
            String appText = Files.readString(appPom);
            appText = MarkerRewriter.rewrite(appText,
                    xmlBegin("APP_DEPENDENCIES"), xmlEnd("APP_DEPENDENCIES"),
                    renderDependencies(plan.appDependencies(), true));
            Files.writeString(appPom, appText);
            steps.add("改写 " + APP_POM + "：按需依赖（两个交付应用继承）");

            for (String config : APP_CONFIGS) {
                Path yamlPath = root.resolve(config);
                String yaml = Files.readString(yamlPath);
                yaml = MarkerRewriter.rewrite(yaml,
                        yamlBegin("MODULE_CONFIG"), yamlEnd("MODULE_CONFIG"), renderConfig(plan.configFragment()));
                Files.writeString(yamlPath, yaml);
            }
            steps.add("改写两个交付应用的 application.yml：模块配置");

            Path templates = root.resolve("forge-templates");
            for (String module : plan.templateModules()) {
                Path source = templates.resolve("modules").resolve(module);
                if (!Files.isDirectory(source)) {
                    throw new IOException("模块模板缺失：" + source);
                }
                copyRecursively(source, root.resolve(module));
                steps.add("落盘模块：" + module);
            }
            for (String file : plan.templateFiles()) {
                Path source = templates.resolve("files").resolve(file);
                if (!Files.isRegularFile(source)) {
                    throw new IOException("文件模板缺失：" + source);
                }
                Path destination = root.resolve(file);
                Files.createDirectories(destination.getParent());
                Files.copy(source, destination);
                String fragment = plan.envFragments().get(file);
                if (fragment != null) {
                    String yaml = Files.readString(destination);
                    yaml = MarkerRewriter.rewrite(yaml,
                            yamlBegin("ENV_CONFIG"), yamlEnd("ENV_CONFIG"), fragment);
                    Files.writeString(destination, yaml);
                }
                steps.add("落盘文件：" + file + (fragment != null ? "（含环境配置）" : ""));
            }

            // On Windows, class files that are currently loaded may be locked.
            // Removing pom.xml and sources is what actually disables the wizard;
            // leftover target/ output is ignored (and cleaned by a later build).
            deleteRecursively(root.resolve("forge-wizard"), true);
            steps.add("移除引导器：forge-wizard/（构建输出可能被占用，已忽略）");

            Receipt receipt = new Receipt(
                    options.version(), selection, plan,
                    DateTimeFormatter.ISO_INSTANT.format(Instant.now()));
            Files.writeString(root.resolve("template.config.json"),
                    MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(receipt));
            Files.writeString(root.resolve("template.init.lock"),
                    "initialized at " + receipt.initializedAt() + "\n");
            steps.add("写入初始化回执与锁文件");

            List<String> problems = verify(root, plan);
            if (!problems.isEmpty()) {
                return new InitResult(false, plan, steps, String.join("；", problems));
            }
            steps.add("校验通过：含环境配置的全部断言");
            return new InitResult(true, plan, steps, null);
        } catch (Exception exception) {
            return new InitResult(false, null, List.of(), exception.getMessage());
        }
    }

    /** Stage 5: post-initialization assertions. */
    public static List<String> verify(Path root, Plan plan) {
        List<String> problems = new ArrayList<>();
        try {
            String parentText = Files.readString(root.resolve("pom.xml"));
            String modules = MarkerRewriter.read(parentText,
                    xmlBegin("MODULES"), xmlEnd("MODULES"));
            if (modules == null || BASE_MODULES.stream()
                    .anyMatch(m -> !modules.contains("<module>" + m + "</module>"))) {
                problems.add("父 POM 四层区间与预期不一致");
            }
            for (Map.Entry<String, String> entry : GROUP_POMS.entrySet()) {
                String text = Files.readString(root.resolve(entry.getValue()));
                String body = MarkerRewriter.read(text,
                        xmlBegin("GROUP_MODULES"), xmlEnd("GROUP_MODULES"));
                if (body == null || plan.modules().stream()
                        .filter(module -> entry.getKey().equals(groupOf(module)))
                        .anyMatch(module -> !body.contains("<module>" + artifactOf(module) + "</module>"))) {
                    problems.add("分组区间与计划不一致：" + entry.getValue());
                }
            }
            String appText = Files.readString(root.resolve(APP_POM));
            String deps = MarkerRewriter.read(appText,
                    xmlBegin("APP_DEPENDENCIES"), xmlEnd("APP_DEPENDENCIES"));
            if (deps == null || plan.appDependencies().stream()
                    .anyMatch(d -> !deps.contains("<artifactId>" + d.artifactId() + "</artifactId>"))) {
                problems.add(APP_POM + " 依赖区间与计划不一致");
            }
            for (String config : APP_CONFIGS) {
                String yaml = Files.readString(root.resolve(config));
                if (MarkerRewriter.read(yaml, yamlBegin("MODULE_CONFIG"), yamlEnd("MODULE_CONFIG")) == null) {
                    problems.add("应用配置 marker 缺失：" + config);
                }
            }
            for (String module : plan.templateModules()) {
                if (!Files.isDirectory(root.resolve(module))) {
                    problems.add("模块目录缺失：" + module);
                }
            }
            for (String file : plan.templateFiles()) {
                if (!Files.isRegularFile(root.resolve(file))) {
                    problems.add("文件缺失：" + file);
                }
            }
            for (Map.Entry<String, String> entry : plan.envFragments().entrySet()) {
                String yaml = Files.readString(root.resolve(entry.getKey()));
                String body = MarkerRewriter.read(yaml,
                        yamlBegin("ENV_CONFIG"), yamlEnd("ENV_CONFIG"));
                if (body == null || !body.contains("port:")) {
                    problems.add("环境配置区间缺失或不含端口：" + entry.getKey());
                }
            }
            if (Files.exists(root.resolve("forge-wizard/pom.xml"))) {
                problems.add("引导器未被移除");
            }
            if (!Files.isRegularFile(root.resolve("template.config.json"))) {
                problems.add("初始化回执缺失");
            }
        } catch (IOException exception) {
            problems.add("校验读取失败：" + exception.getMessage());
        }
        return problems;
    }

    /** Restore the most recent snapshot (does not remove files created after it). */
    public static Path rollback(Path root) throws IOException {
        Path backups = root.resolve(".init-backup");
        if (!Files.isDirectory(backups)) {
            throw new IOException("没有可回滚的快照");
        }
        Path latest;
        try (var stream = Files.list(backups)) {
            latest = stream.filter(Files::isDirectory)
                    .max(Comparator.comparing(p -> p.getFileName().toString()))
                    .orElseThrow(() -> new IOException("没有可回滚的快照"));
        }
        try (var stream = Files.walk(latest)) {
            for (Path source : stream.filter(Files::isRegularFile).toList()) {
                Path destination = root.resolve(latest.relativize(source));
                Files.createDirectories(destination.getParent());
                Files.copy(source, destination);
            }
        }
        return latest;
    }

    private static void copyRecursively(Path source, Path target) throws IOException {
        try (var stream = Files.walk(source)) {
            for (Path path : stream.toList()) {
                Path destination = target.resolve(source.relativize(path));
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination);
                }
            }
        }
    }

    private static void deleteRecursively(Path path, boolean lenient) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (var stream = Files.walk(path)) {
            for (Path item : stream.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    Files.deleteIfExists(item);
                } catch (IOException exception) {
                    if (!lenient) {
                        throw exception;
                    }
                }
            }
        }
    }
}
