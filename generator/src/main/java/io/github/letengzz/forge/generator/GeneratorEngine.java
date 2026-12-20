package io.github.letengzz.forge.generator;

import freemarker.core.TemplateClassResolver;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;
import io.github.letengzz.forge.generator.GeneratorModel.DataSource;
import io.github.letengzz.forge.generator.GeneratorModel.Dep;
import io.github.letengzz.forge.generator.GeneratorModel.GenerateResult;
import io.github.letengzz.forge.generator.GeneratorModel.Group;
import io.github.letengzz.forge.generator.GeneratorModel.Option;
import io.github.letengzz.forge.generator.GeneratorModel.Options;
import io.github.letengzz.forge.generator.GeneratorModel.Plan;
import io.github.letengzz.forge.generator.GeneratorModel.Project;
import io.github.letengzz.forge.generator.GeneratorModel.ProjectDefaults;
import io.github.letengzz.forge.generator.GeneratorModel.Rule;
import io.github.letengzz.forge.generator.GeneratorModel.RuleHit;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import tools.jackson.databind.json.JsonMapper;

/**
 * FreeMarker-backed generator engine.
 *
 * <p>Templates live under {@code templates/}: {@code project/} is always
 * rendered, {@code modules/<path>/} is rendered for each selected module and
 * {@code foundations/<value>/} for each selected foundation option.
 * {@code wrapper/} is copied verbatim.</p>
 *
 * <p>Interpolation uses the square-bracket syntax ({@code [=expr]}) so literal
 * Spring placeholders such as {@code ${REDIS_HOST:localhost}} or Maven
 * properties such as {@code ${project.version}} pass through untouched.</p>
 */
public final class GeneratorEngine {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final String TEMPLATE_ROOT = "templates/";
    private static final String PACKAGE_PLACEHOLDER = "__PKG__";
    private static final String RECEIPT_FILE = "generator.config.json";
    private static final String STAGING_PREFIX = ".forge-stage-";
    private static final List<String> APP_NAMES = List.of("admin-web", "mobile-api");
    private static final List<String> LAYERS = List.of("platform", "business", "integration", "application");
    private static final Set<String> PROJECT_FIELDS = Set.of(
            "name", "groupId", "package", "version", "javaVersion", "springBootVersion");
    private static final Set<String> ENV_FIELDS = Set.of("ports", "datasource");
    private static final Set<String> PORT_FIELDS = Set.of("admin-web", "mobile-api");
    private static final Set<String> DATASOURCE_FIELDS = Set.of("url", "username", "password", "driver");
    private static final Set<String> OWNED_ROOTS =
            Set.of("platform", "business", "integration", "application", ".mvn");
    private static final Set<String> OWNED_ROOT_FILES =
            Set.of("pom.xml", "mvnw", "mvnw.cmd", "README.md", ".gitignore", RECEIPT_FILE);

    private static final Pattern PROJECT_NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9._-]*$");
    private static final Pattern GROUP_ID = Pattern.compile("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*$");
    private static final Pattern PACKAGE_NAME =
            Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*$");
    private static final Pattern VERSION = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]*$");
    private static final Pattern DIGITS = Pattern.compile("^\\d+$");

    private GeneratorEngine() {
    }

    public static Options loadOptions() throws IOException {
        try (InputStream in = GeneratorEngine.class.getResourceAsStream("/options.json")) {
            if (in == null) {
                throw new IOException("候选清单缺失：/options.json");
            }
            return MAPPER.readValue(in, Options.class);
        }
    }

    // ------------------------------------------------------------------
    // Selection and project resolution
    // ------------------------------------------------------------------

    /**
     * Shape validation against the candidate whitelist, then defaults and
     * stable ordering. Keeps old selection files working: an old {@code auth}
     * field is treated as an alias of {@code security}.
     */
    public static Map<String, Object> normalize(Options options, Map<String, Object> raw) {
        Map<String, Group> index = new LinkedHashMap<>();
        for (Group group : options.groups()) {
            index.put(group.key(), group);
        }
        if (raw != null) {
            for (Object key : raw.keySet()) {
                if (!(key instanceof String name) || !(index.containsKey(name) || "auth".equals(name)
                        || "environments".equals(name) || "project".equals(name))) {
                    throw new IllegalArgumentException("未知分组：" + key);
                }
            }
            projectSection(raw);
        }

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
                List<String> whitelist = new ArrayList<>(allowed);
                ordered.sort(Comparator.comparingInt(whitelist::indexOf));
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

    private static Map<String, Object> normalizeEnvironments(
            Options options, Map<String, Object> selection, Object raw) {
        Map<?, ?> envs = Map.of();
        if (raw != null) {
            if (!(raw instanceof Map<?, ?> map)) {
                throw new IllegalArgumentException("environments 必须是对象");
            }
            envs = map;
            for (Object key : envs.keySet()) {
                if (!(key instanceof String name) || !(name.equals("dev") || name.equals("prod"))) {
                    throw new IllegalArgumentException("未知环境：" + key);
                }
            }
        }
        DataSource defaults = options.databaseDefaults() == null
                ? defaultDataSource()
                : options.databaseDefaults();
        boolean hasDatabase = !"none".equals(selection.get("persistence"));

        Map<String, Object> result = new LinkedHashMap<>();
        for (String env : List.of("dev", "prod")) {
            Map<?, ?> envMap = Map.of();
            Object envValue = envs.get(env);
            if (envValue != null) {
                if (!(envValue instanceof Map<?, ?> map)) {
                    throw new IllegalArgumentException("environments." + env + " 必须是对象");
                }
                rejectUnknownFields(map, ENV_FIELDS, "environments." + env);
                envMap = map;
            }
            Map<?, ?> portsRaw = Map.of();
            Object portsValue = envMap.get("ports");
            if (portsValue != null) {
                if (!(portsValue instanceof Map<?, ?> map)) {
                    throw new IllegalArgumentException("environments." + env + ".ports 必须是对象");
                }
                rejectUnknownFields(map, PORT_FIELDS, "environments." + env + ".ports");
                portsRaw = map;
            }
            Map<String, Integer> fallbackPorts = options.environmentDefaults() == null
                    ? Map.of() : options.environmentDefaults().getOrDefault(env, Map.of());

            Map<String, Integer> ports = new LinkedHashMap<>();
            for (String app : APP_NAMES) {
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
            if (ports.get("admin-web").equals(ports.get("mobile-api"))) {
                throw new IllegalArgumentException(env + " 环境端口冲突：admin-web 与 mobile-api 不能使用同一端口 "
                        + ports.get("admin-web"));
            }

            Map<String, Object> envOut = new LinkedHashMap<>();
            envOut.put("ports", ports);
            Object datasourceValue = envMap.get("datasource");
            Map<?, ?> dbRaw = Map.of();
            if (datasourceValue != null) {
                if (!(datasourceValue instanceof Map<?, ?> map)) {
                    throw new IllegalArgumentException("environments." + env + ".datasource 必须是对象");
                }
                rejectUnknownFields(map, DATASOURCE_FIELDS, "environments." + env + ".datasource");
                dbRaw = map;
                if (!hasDatabase && !dbRaw.isEmpty()) {
                    throw new IllegalArgumentException(
                            "environments." + env + ".datasource：未选择持久化时不能填写数据源");
                }
            }
            if (hasDatabase) {
                String label = "environments." + env + ".datasource.";
                Map<String, String> database = new LinkedHashMap<>();
                database.put("url", stringValue(dbRaw.get("url"), defaults.url(), label + "url"));
                database.put("username", stringValue(dbRaw.get("username"), defaults.username(), label + "username"));
                database.put("password", stringValue(dbRaw.get("password"), defaults.password(), label + "password"));
                database.put("driver", stringValue(dbRaw.get("driver"), defaults.driver(), label + "driver"));
                envOut.put("datasource", database);
            }
            result.put(env, envOut);
        }
        return result;
    }

    private static DataSource defaultDataSource() {
        return new DataSource("jdbc:h2:mem:forge;DB_CLOSE_DELAY=-1", "sa", "", "org.h2.Driver");
    }

    private static String stringValue(Object value, String fallback) {
        return stringValue(value, fallback, "配置值");
    }

    private static String stringValue(Object value, String fallback, String field) {
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof String str)) {
            throw new IllegalArgumentException(field + " 必须是字符串：" + value);
        }
        return str;
    }

    /** Validates the optional {@code project} object: an object containing known fields only. */
    private static Map<?, ?> projectSection(Map<String, Object> rawSelection) {
        if (rawSelection == null || rawSelection.get("project") == null) {
            return Map.of();
        }
        Object value = rawSelection.get("project");
        if (!(value instanceof Map<?, ?> project)) {
            throw new IllegalArgumentException("project 必须是对象");
        }
        rejectUnknownFields(project, PROJECT_FIELDS, "project");
        return project;
    }

    private static void rejectUnknownFields(Map<?, ?> map, Set<String> allowed, String label) {
        for (Object key : map.keySet()) {
            if (!(key instanceof String name) || !allowed.contains(name)) {
                throw new IllegalArgumentException(label + " 存在未知字段：" + key);
            }
        }
    }

    /**
     * Resolve project coordinates: built-in defaults, then selection.project,
     * then explicit CLI overrides (highest priority). When no base package is
     * given it is derived from groupId + project name.
     */
    public static Project resolveProject(
            Options options, Map<String, Object> rawSelection, Map<String, String> overrides) {
        ProjectDefaults defaults = options.projectDefaults() == null
                ? new ProjectDefaults("forge", "io.github.letengzz", "0.0.1-SNAPSHOT", "25", "4.2.1")
                : options.projectDefaults();
        String name = defaults.name();
        String groupId = defaults.groupId();
        String version = defaults.version();
        String javaVersion = defaults.javaVersion();
        String bootVersion = defaults.springBootVersion();
        String basePackage = null;

        Map<?, ?> project = projectSection(rawSelection);
        name = stringValue(project.get("name"), name, "project.name");
        groupId = stringValue(project.get("groupId"), groupId, "project.groupId");
        version = stringValue(project.get("version"), version, "project.version");
        javaVersion = stringValue(project.get("javaVersion"), javaVersion, "project.javaVersion");
        bootVersion = stringValue(project.get("springBootVersion"), bootVersion, "project.springBootVersion");
        if (project.get("package") != null) {
            basePackage = stringValue(project.get("package"), "", "project.package");
        }
        if (overrides != null) {
            name = overrides.getOrDefault("name", name);
            groupId = overrides.getOrDefault("groupId", groupId);
            version = overrides.getOrDefault("version", version);
            javaVersion = overrides.getOrDefault("javaVersion", javaVersion);
            bootVersion = overrides.getOrDefault("springBootVersion", bootVersion);
            if (overrides.containsKey("basePackage")) {
                basePackage = overrides.get("basePackage");
            }
        }
        if (basePackage == null || basePackage.isBlank()) {
            basePackage = defaultBasePackage(groupId, name);
        }

        if (!PROJECT_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("项目名非法（字母开头，仅字母数字 . _ -）：" + name);
        }
        if (!GROUP_ID.matcher(groupId).matches()) {
            throw new IllegalArgumentException("groupId 非法：" + groupId);
        }
        if (!PACKAGE_NAME.matcher(basePackage).matches()) {
            throw new IllegalArgumentException("基础包名非法：" + basePackage);
        }
        if (!VERSION.matcher(version).matches()) {
            throw new IllegalArgumentException("版本号非法：" + version);
        }
        if (!DIGITS.matcher(javaVersion).matches()) {
            throw new IllegalArgumentException("Java 版本非法：" + javaVersion);
        }
        if (!VERSION.matcher(bootVersion).matches()) {
            throw new IllegalArgumentException("Spring Boot 版本非法：" + bootVersion);
        }
        return new Project(name, groupId, basePackage, version, javaVersion, bootVersion);
    }

    /** Default base package for a project: groupId + a legal lower-case package segment. */
    public static String defaultBasePackage(String groupId, String projectName) {
        return groupId + "." + packageSegment(projectName);
    }

    /** "spring-boot-forge" -> "springbootforge"; used to derive a valid package segment. */
    private static String packageSegment(String projectName) {
        String cleaned = projectName.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        if (cleaned.isEmpty()) {
            return "app";
        }
        return Character.isDigit(cleaned.charAt(0)) ? "app" + cleaned : cleaned;
    }

    // ------------------------------------------------------------------
    // Plan
    // ------------------------------------------------------------------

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

    private static String artifactOf(String modulePath) {
        int slash = modulePath.lastIndexOf('/');
        return slash < 0 ? modulePath : modulePath.substring(slash + 1);
    }

    private static String layerOf(String modulePath) {
        int slash = modulePath.indexOf('/');
        return slash < 0 ? "" : modulePath.substring(0, slash);
    }

    /** Rule matching. Hits are advisory. */
    public static List<RuleHit> ruleHits(Options options, Map<String, Object> selection) {
        List<RuleHit> hits = new ArrayList<>();
        if (options.rules() == null) {
            return hits;
        }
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

    /** Build the complete generation plan without touching the filesystem. */
    public static Plan plan(Options options, Map<String, Object> selection) {
        List<Option> chosen = picked(options, selection);
        List<String> modules = new ArrayList<>();
        List<Dep> managed = new ArrayList<>();
        List<Dep> appDeps = new ArrayList<>();
        List<String> foundations = new ArrayList<>();

        for (Option option : chosen) {
            if (option.module() != null && !modules.contains(option.module())) {
                modules.add(option.module());
                String artifact = artifactOf(option.module());
                managed.add(new Dep("${project.groupId}", artifact, "${project.version}", null));
                appDeps.add(new Dep("${project.groupId}", artifact, null, null));
            }
            appDeps.addAll(option.safeAppDeps());
        }
        Object foundationValue = selection.get("foundation");
        if (foundationValue instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String str) {
                    foundations.add(str);
                }
            }
        }
        return new Plan(
                List.copyOf(modules),
                List.copyOf(managed),
                List.copyOf(appDeps),
                List.copyOf(foundations),
                ruleHits(options, selection),
                selection);
    }

    // ------------------------------------------------------------------
    // Template model
    // ------------------------------------------------------------------

    public static Map<String, Object> context(Project project, Options options, Plan plan) {
        Map<String, Object> selection = plan.selection();
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("projectName", project.name());
        ctx.put("groupId", project.groupId());
        ctx.put("basePackage", project.basePackage());
        ctx.put("basePackagePath", project.basePackage().replace('.', '/'));
        ctx.put("version", project.version());
        ctx.put("javaVersion", project.javaVersion());
        ctx.put("springBootVersion", project.springBootVersion());

        String cache = String.valueOf(selection.get("cache"));
        String security = String.valueOf(selection.get("security"));
        String persistence = String.valueOf(selection.get("persistence"));
        List<String> foundations = plan.foundationOptions();

        ctx.put("cache", cache);
        ctx.put("security", security);
        ctx.put("persistence", persistence);
        ctx.put("foundation", foundations);
        ctx.put("redis", "redis".equals(cache));
        ctx.put("springSecurity", "spring-security".equals(security));
        ctx.put("saToken", "sa-token".equals(security));
        ctx.put("hasPersistence", !"none".equals(persistence));
        ctx.put("jdbc", "jdbc".equals(persistence));
        ctx.put("jpa", "jpa".equals(persistence));
        ctx.put("mybatisPlus", "mybatis-plus".equals(persistence));
        ctx.put("mybatisFlex", "mybatis-flex".equals(persistence));
        ctx.put("envConfig", foundations.contains("env-config"));
        ctx.put("cors", foundations.contains("cors"));
        ctx.put("openapi", foundations.contains("openapi"));
        ctx.put("structuredLogging", foundations.contains("structured-logging"));

        ctx.put("environments", selection.get("environments"));
        ctx.put("datasource", datasourceMap(options, selection));

        List<String> moduleArtifacts = new ArrayList<>();
        List<String> platformModules = new ArrayList<>();
        List<String> integrationModules = new ArrayList<>();
        for (String module : plan.modules()) {
            String artifact = artifactOf(module);
            moduleArtifacts.add(artifact);
            if ("platform".equals(layerOf(module))) {
                platformModules.add(artifact);
            } else if ("integration".equals(layerOf(module))) {
                integrationModules.add(artifact);
            }
        }
        ctx.put("modules", plan.modules());
        ctx.put("moduleArtifacts", moduleArtifacts);
        ctx.put("platformModules", platformModules);
        ctx.put("integrationModules", integrationModules);
        ctx.put("managedDependencies", depMaps(plan.managedDependencies()));
        ctx.put("appDependencies", depMaps(plan.appDependencies()));
        ctx.put("selectedOptions", pickedOptions(options, selection));
        ctx.put("ruleHits", ruleHits(plan.ruleHits()));
        return ctx;
    }

    /**
     * Base datasource written into {@code application.yml}. When persistence is
     * selected the normalized {@code dev} datasource is used, so a custom
     * datasource from the selection applies even without {@code env-config};
     * otherwise it falls back to the built-in defaults.
     */
    private static Map<String, Object> datasourceMap(Options options, Map<String, Object> selection) {
        Map<String, Object> map = new LinkedHashMap<>();
        Object environments = selection.get("environments");
        if (environments instanceof Map<?, ?> envMap
                && envMap.get("dev") instanceof Map<?, ?> dev
                && dev.get("datasource") instanceof Map<?, ?> custom) {
            map.put("url", custom.get("url"));
            map.put("username", custom.get("username"));
            map.put("password", custom.get("password"));
            map.put("driver", custom.get("driver"));
            return map;
        }
        DataSource ds = options.databaseDefaults() == null
                ? defaultDataSource()
                : options.databaseDefaults();
        map.put("url", ds.url());
        map.put("username", ds.username());
        map.put("password", ds.password());
        map.put("driver", ds.driver());
        return map;
    }

    private static List<Map<String, Object>> depMaps(List<Dep> deps) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Dep dep : deps) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("groupId", dep.groupId());
            map.put("artifactId", dep.artifactId());
            if (dep.version() != null) {
                map.put("version", dep.version());
            }
            if (dep.scope() != null) {
                map.put("scope", dep.scope());
            }
            result.add(map);
        }
        return result;
    }

    private static List<Map<String, Object>> pickedOptions(Options options, Map<String, Object> selection) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Group group : options.groups()) {
            Object raw = selection.get(group.key());
            List<Object> values = raw instanceof List<?> list ? new ArrayList<>(list) : List.of(raw);
            for (Object value : values) {
                for (Option option : group.options()) {
                    if (option.value().equals(value) && !"none".equals(value)) {
                        Map<String, Object> map = new LinkedHashMap<>();
                        map.put("key", group.key());
                        map.put("groupLabel", group.label());
                        map.put("value", option.value());
                        map.put("label", option.label());
                        map.put("desc", option.desc());
                        map.put("module", option.module() == null ? "" : option.module());
                        result.add(map);
                        break;
                    }
                }
            }
        }
        return result;
    }

    private static List<Map<String, Object>> ruleHits(List<RuleHit> hits) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (RuleHit hit : hits) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("level", hit.level());
            map.put("message", hit.message());
            result.add(map);
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Template discovery and rendering
    // ------------------------------------------------------------------

    private record Entry(String template, String output, boolean rendered) {
    }

    private static List<Entry> collectEntries(Project project, Plan plan) throws IOException {
        List<Entry> entries = new ArrayList<>();
        String pkgPath = project.basePackage().replace('.', '/');
        List<String> projectFiles = listTemplates("project/");
        if (projectFiles.isEmpty()) {
            throw new IOException("项目模板缺失：templates/project/");
        }
        for (String relative : projectFiles) {
            entries.add(entry("project/" + relative, relative, pkgPath));
        }
        List<String> wrapperFiles = listTemplates("wrapper/");
        for (String relative : wrapperFiles) {
            entries.add(new Entry("wrapper/" + relative, relative, false));
        }
        for (String module : plan.modules()) {
            String prefix = "modules/" + module + "/";
            List<String> files = listTemplates(prefix);
            if (files.isEmpty()) {
                throw new IOException("模块模板缺失：" + prefix);
            }
            for (String relative : files) {
                entries.add(entry(prefix + relative, module + "/" + relative, pkgPath));
            }
        }
        for (String foundation : plan.foundationOptions()) {
            String prefix = "foundations/" + foundation + "/";
            List<String> files = listTemplates(prefix);
            for (String relative : files) {
                entries.add(entry(prefix + relative, relative, pkgPath));
            }
        }
        return entries;
    }

    private static Entry entry(String template, String relativeOutput, String pkgPath) {
        if (relativeOutput == null || relativeOutput.isBlank()) {
            throw new IllegalStateException("模板输出路径为空：" + template);
        }
        if (relativeOutput.startsWith("/") || relativeOutput.startsWith("\\")
                || relativeOutput.contains("\\")) {
            throw new IllegalStateException("模板输出路径非法：" + relativeOutput);
        }
        boolean rendered = relativeOutput.endsWith(".ftl");
        String output = rendered ? relativeOutput.substring(0, relativeOutput.length() - 4) : relativeOutput;
        output = output.replace(PACKAGE_PLACEHOLDER, pkgPath);
        validateRelativeOutput(output, template);
        return new Entry(template, output, rendered);
    }

    private static void validateRelativeOutput(String output, String template) {
        if (output.isBlank() || output.startsWith("/") || output.contains("\\")) {
            throw new IllegalStateException("模板输出路径非法：" + output + "（模板 " + template + "）");
        }
        for (String segment : output.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new IllegalStateException("模板输出路径非法：" + output + "（模板 " + template + "）");
            }
        }
    }

    /**
     * List template files under {@code templates/<subPrefix>} both when running
     * from {@code target/classes} (file protocol) and from the shaded jar.
     */
    private static List<String> listTemplates(String subPrefix) throws IOException {
        URL marker = GeneratorEngine.class.getClassLoader().getResource("templates/project/pom.xml.ftl");
        if (marker == null) {
            throw new IOException("模板资源缺失：templates/project/pom.xml.ftl");
        }
        if ("file".equals(marker.getProtocol())) {
            Path templateRoot;
            try {
                templateRoot = Path.of(marker.toURI());
            } catch (URISyntaxException exception) {
                throw new IOException(exception);
            }
            while (templateRoot.getFileName() == null
                    || !"templates".equals(templateRoot.getFileName().toString())) {
                templateRoot = templateRoot.getParent();
                if (templateRoot == null) {
                    throw new IOException("无法定位模板根目录");
                }
            }
            Path dir = templateRoot.resolve(subPrefix);
            if (!Files.isDirectory(dir)) {
                return List.of();
            }
            try (Stream<Path> stream = Files.walk(dir)) {
                return stream.filter(Files::isRegularFile)
                        .map(path -> dir.relativize(path).toString().replace('\\', '/'))
                        .sorted()
                        .toList();
            }
        }
        URLConnection connection = marker.openConnection();
        if (!(connection instanceof JarURLConnection jarConnection)) {
            throw new IOException("不支持模板资源协议：" + marker.getProtocol());
        }
        String markerEntry = jarConnection.getEntryName();
        int rootIndex = markerEntry == null ? -1 : markerEntry.indexOf(TEMPLATE_ROOT);
        if (rootIndex < 0) {
            throw new IOException("无法定位模板根目录：" + markerEntry);
        }
        String rootEntry = markerEntry.substring(0, rootIndex + TEMPLATE_ROOT.length());
        Path jarPath;
        try {
            jarPath = Path.of(jarConnection.getJarFileURL().toURI());
        } catch (URISyntaxException exception) {
            throw new IOException(exception);
        }
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            List<String> result = new ArrayList<>();
            Enumeration<JarEntry> jarEntries = jar.entries();
            while (jarEntries.hasMoreElements()) {
                JarEntry jarEntry = jarEntries.nextElement();
                if (jarEntry.isDirectory()) {
                    continue;
                }
                String name = jarEntry.getName();
                if (name.startsWith(rootEntry)) {
                    String relative = name.substring(rootEntry.length());
                    if (relative.startsWith(subPrefix)) {
                        result.add(relative.substring(subPrefix.length()));
                    }
                }
            }
            result.sort(Comparator.naturalOrder());
            return result;
        }
    }

    private static Configuration freeMarker() {
        Configuration configuration = new Configuration(Configuration.VERSION_2_3_35);
        configuration.setClassLoaderForTemplateLoading(GeneratorEngine.class.getClassLoader(), "templates");
        configuration.setDefaultEncoding("UTF-8");
        configuration.setOutputEncoding("UTF-8");
        configuration.setNumberFormat("computer");
        configuration.setInterpolationSyntax(Configuration.SQUARE_BRACKET_INTERPOLATION_SYNTAX);
        configuration.setTagSyntax(Configuration.SQUARE_BRACKET_TAG_SYNTAX);
        configuration.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        configuration.setLogTemplateExceptions(false);
        configuration.setWrapUncheckedExceptions(true);
        // Templates never need to instantiate classes, call ?api or resolve localized files.
        configuration.setNewBuiltinClassResolver(TemplateClassResolver.ALLOWS_NOTHING_RESOLVER);
        configuration.setAPIBuiltinEnabled(false);
        configuration.setLocalizedLookup(false);
        return configuration;
    }

    // ------------------------------------------------------------------
    // Generation
    // ------------------------------------------------------------------

    public static GenerateResult generate(
            Project project, Options options, Map<String, Object> selection,
            Path out, boolean force, boolean dryRun) {
        try {
            Plan plan = plan(options, selection);
            List<String> steps = new ArrayList<>();
            List<Entry> entries = collectEntries(project, plan);
            Set<String> duplicates = new LinkedHashSet<>();
            Set<String> seen = new LinkedHashSet<>();
            for (Entry entry : entries) {
                if (!seen.add(entry.output())) {
                    duplicates.add(entry.output());
                }
            }
            if (!duplicates.isEmpty()) {
                throw new IllegalStateException("模板输出路径冲突：" + duplicates);
            }
            List<String> files = List.copyOf(seen);

            if (dryRun) {
                steps.add("[预演] 输出目录：" + out.toAbsolutePath().normalize());
                steps.add("[预演] 项目坐标：" + project.groupId() + ":" + project.name() + ":" + project.version());
                steps.add("[预演] 基础包名：" + project.basePackage());
                steps.add("[预演] 模块：" + plan.modules());
                steps.add("[预演] 应用依赖：" + plan.appDependencies().size() + " 项");
                steps.add("[预演] 基础配置：" + plan.foundationOptions());
                steps.add("[预演] 文件数量：" + files.size() + " 个");
                steps.add("[预演] 规则提示：" + plan.ruleHits().size() + " 条");
                steps.add("[预演] 不写入任何文件");
                return new GenerateResult(true, project, plan, steps, null, out, files);
            }

            Path absoluteOut = out.toAbsolutePath().normalize();
            if (Files.exists(out, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.isSymbolicLink(out)) {
                    return new GenerateResult(false, project, plan, steps,
                            "输出路径不能是符号链接：" + out, out, files);
                }
                if (!Files.isDirectory(out, LinkOption.NOFOLLOW_LINKS)) {
                    return new GenerateResult(false, project, plan, steps,
                            "输出路径不是目录：" + out, out, files);
                }
                boolean empty;
                try (Stream<Path> stream = Files.list(out)) {
                    empty = stream.findAny().isEmpty();
                }
                if (!empty && !force) {
                    return new GenerateResult(false, project, plan, steps,
                            "输出目录非空：" + out + "（使用 --force 覆盖，或换一个目录）", out, files);
                }
            }
            Path parent = absoluteOut.getParent();
            if (parent == null) {
                return new GenerateResult(false, project, plan, steps,
                        "输出目录非法：" + out, out, files);
            }
            Files.createDirectories(parent);
            Path staging = Files.createTempDirectory(parent, STAGING_PREFIX);
            try {
                Map<String, Object> context = context(project, options, plan);
                Configuration configuration = freeMarker();
                int rendered = 0;
                int copied = 0;
                for (Entry entry : entries) {
                    renderEntry(staging, entry, context, configuration);
                    if (entry.rendered()) {
                        rendered++;
                    } else {
                        copied++;
                    }
                }
                Files.writeString(staging.resolve(RECEIPT_FILE),
                        MAPPER.writerWithDefaultPrettyPrinter()
                                .writeValueAsString(receipt(project, options, plan, files)),
                        StandardCharsets.UTF_8);

                List<String> stagedProblems = verify(staging, project, plan);
                if (!stagedProblems.isEmpty()) {
                    return new GenerateResult(false, project, plan, steps,
                            String.join("；", stagedProblems), out, files);
                }

                if (!Files.exists(absoluteOut, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectories(absoluteOut);
                } else if (Files.isSymbolicLink(absoluteOut)
                        || !Files.isDirectory(absoluteOut, LinkOption.NOFOLLOW_LINKS)) {
                    return new GenerateResult(false, project, plan, steps,
                            "输出路径不是安全的目录：" + out, out, files);
                }
                for (Entry entry : entries) {
                    ensureSafeTarget(absoluteOut, entry.output());
                    Path destination = absoluteOut.resolve(entry.output());
                    if (destination.getParent() != null) {
                        Files.createDirectories(destination.getParent());
                    }
                    Files.copy(staging.resolve(entry.output()), destination,
                            StandardCopyOption.REPLACE_EXISTING);
                    applyExecutable(entry.output(), destination);
                }
                // Clean up using the previous receipt before replacing it with the new one.
                Set<String> keep = new HashSet<>(seen);
                keep.add(RECEIPT_FILE);
                int removed = cleanupStale(absoluteOut, keep, project, options);
                if (removed > 0) {
                    steps.add("清理上次生成、本次不再需要的文件：" + removed + " 个");
                }
                ensureSafeTarget(absoluteOut, RECEIPT_FILE);
                Files.copy(staging.resolve(RECEIPT_FILE), absoluteOut.resolve(RECEIPT_FILE),
                        StandardCopyOption.REPLACE_EXISTING);
                steps.add("输出目录：" + absoluteOut);
                steps.add("渲染模板：" + rendered + " 个，静态复制：" + copied + " 个");
                steps.add("写入生成回执：" + RECEIPT_FILE);

                List<String> problems = verify(absoluteOut, project, plan);
                if (!problems.isEmpty()) {
                    return new GenerateResult(false, project, plan, steps,
                            String.join("；", problems), out, files);
                }
                steps.add("校验通过：根 POM、分组 POM、应用依赖、模块目录、基础配置与回执");
                return new GenerateResult(true, project, plan, steps, null, out, files);
            } finally {
                deleteTree(staging);
            }
        } catch (Exception exception) {
            return new GenerateResult(false, null, null, List.of(), exception.getMessage(), out, List.of());
        }
    }

    private static void renderEntry(
            Path root, Entry entry, Map<String, Object> context, Configuration configuration)
            throws IOException, TemplateException {
        ensureSafeTarget(root, entry.output());
        Path destination = root.resolve(entry.output());
        if (destination.getParent() != null) {
            Files.createDirectories(destination.getParent());
        }
        if (entry.rendered()) {
            Template template = configuration.getTemplate(entry.template());
            StringWriter writer = new StringWriter();
            template.process(context, writer);
            Files.writeString(destination, writer.toString(), StandardCharsets.UTF_8);
        } else {
            try (InputStream in = GeneratorEngine.class.getClassLoader()
                    .getResourceAsStream(TEMPLATE_ROOT + entry.template())) {
                if (in == null) {
                    throw new IOException("模板资源缺失：" + entry.template());
                }
                Files.copy(in, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        applyExecutable(entry.output(), destination);
    }

    private static void applyExecutable(String relative, Path target) throws IOException {
        if (!"mvnw".equals(relative)) {
            return;
        }
        try {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwxr-xr-x"));
        } catch (UnsupportedOperationException ignored) {
            // Non-POSIX file systems have no executable bit to set.
        }
    }

    private static void ensureSafeTarget(Path root, String relative) throws IOException {
        if (!isSafeRelative(relative)) {
            throw new IOException("非法输出路径：" + relative);
        }
        Path resolved = root.resolve(relative).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            throw new IOException("输出路径越界：" + relative);
        }
        Path current = root;
        String[] segments = relative.split("/");
        for (int i = 0; i < segments.length; i++) {
            current = current.resolve(segments[i]);
            if (Files.isSymbolicLink(current)) {
                throw new IOException("拒绝通过符号链接写入：" + relative);
            }
            boolean last = i == segments.length - 1;
            if (!last && Files.exists(current, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("输出路径父级不是目录：" + relative);
            }
        }
    }

    private static boolean isSafeRelative(String relative) {
        if (relative == null || relative.isBlank() || relative.startsWith("/")
                || relative.contains("\\")) {
            return false;
        }
        for (String segment : relative.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    private static void deleteTree(Path root) {
        if (root == null || !Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best-effort cleanup of our private staging directory.
                }
            }
        } catch (IOException ignored) {
            // Best-effort cleanup of our private staging directory.
        }
    }

    /**
     * Remove files written by a previous generation that are not part of the
     * current output. Only runs when the output directory carries a valid
     * generator receipt. Cleanup is restricted to paths that the current
     * template tree can produce, never follows symbolic links and ignores
     * forged or malformed receipts.
     */
    private static int cleanupStale(
            Path out, Set<String> currentFiles, Project project, Options options) throws IOException {
        Path receiptPath = out.resolve(RECEIPT_FILE);
        if (!Files.isRegularFile(receiptPath, LinkOption.NOFOLLOW_LINKS)
                || Files.isSymbolicLink(receiptPath)) {
            return 0;
        }
        Map<?, ?> receipt;
        try {
            receipt = MAPPER.readValue(Files.readString(receiptPath, StandardCharsets.UTF_8), Map.class);
        } catch (RuntimeException exception) {
            return 0;
        }
        if (!"forge-generator".equals(receipt.get("generator"))) {
            return 0;
        }
        Set<String> known = knownOutputs(project, options);
        Set<String> previous = new LinkedHashSet<>();
        Object listed = receipt.get("files");
        if (listed instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String path && isSafeRelative(path)) {
                    previous.add(path);
                }
            }
        } else {
            // Legacy receipts did not record files: only consider paths that
            // the current template tree is able to generate.
            previous.addAll(known);
        }
        int removed = 0;
        for (String relative : previous) {
            if (currentFiles.contains(relative) || !known.contains(relative)
                    || !isSafeRelative(relative)) {
                continue;
            }
            Path target = safeExistingPath(out, relative);
            if (target == null) {
                continue;
            }
            if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && Files.deleteIfExists(target)) {
                removed++;
                pruneEmptyParents(target.getParent(), out);
            }
        }
        return removed;
    }

    private static Path safeExistingPath(Path root, String relative) {
        Path resolved = root.resolve(relative).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            return null;
        }
        Path current = root;
        for (String segment : relative.split("/")) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                return null;
            }
        }
        return resolved;
    }

    /** Every output path the current template tree can produce for this project. */
    private static Set<String> knownOutputs(Project project, Options options) throws IOException {
        String pkgPath = project.basePackage().replace('.', '/');
        Set<String> outputs = new LinkedHashSet<>();
        addKnownOutputs(outputs, "project/", "", pkgPath);
        addKnownOutputs(outputs, "wrapper/", "", pkgPath);
        for (Group group : options.groups()) {
            for (Option option : group.options()) {
                if (option.module() != null && !option.module().isBlank()) {
                    addKnownOutputs(outputs, "modules/" + option.module() + "/",
                            option.module() + "/", pkgPath);
                }
                if ("foundation".equals(group.key())) {
                    addKnownOutputs(outputs, "foundations/" + option.value() + "/", "", pkgPath);
                }
            }
        }
        return outputs;
    }

    private static void addKnownOutputs(
            Set<String> outputs, String prefix, String outputPrefix, String pkgPath) throws IOException {
        for (String relative : listTemplates(prefix)) {
            outputs.add(entry(prefix + relative, outputPrefix + relative, pkgPath).output());
        }
    }

    private static void pruneEmptyParents(Path dir, Path root) throws IOException {
        Path current = dir;
        while (current != null && !current.equals(root) && current.startsWith(root)) {
            if (Files.isSymbolicLink(current) || !Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            try (Stream<Path> entries = Files.list(current)) {
                if (entries.findAny().isPresent()) {
                    return;
                }
            }
            Files.deleteIfExists(current);
            current = current.getParent();
        }
    }

    private static Map<String, Object> receipt(
            Project project, Options options, Plan plan, List<String> files) {
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("generator", "forge-generator");
        receipt.put("optionsVersion", options.version());
        receipt.put("generatedAt", DateTimeFormatter.ISO_INSTANT.format(Instant.now()));
        Map<String, Object> projectMap = new LinkedHashMap<>();
        projectMap.put("name", project.name());
        projectMap.put("groupId", project.groupId());
        projectMap.put("package", project.basePackage());
        projectMap.put("version", project.version());
        projectMap.put("javaVersion", project.javaVersion());
        projectMap.put("springBootVersion", project.springBootVersion());
        receipt.put("project", projectMap);
        receipt.put("selection", maskSecrets(plan.selection()));
        receipt.put("modules", plan.modules());
        receipt.put("foundation", plan.foundationOptions());
        receipt.put("ruleHits", ruleHits(plan.ruleHits()));
        receipt.put("files", files);
        return receipt;
    }

    /** Never persist datasource passwords or other secrets into the receipt. */
    private static Object maskSecrets(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                String lower = key.toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("password") || lower.contains("secret") || lower.contains("token")) {
                    copy.put(key, "***");
                } else {
                    copy.put(key, maskSecrets(entry.getValue()));
                }
            }
            return copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>();
            for (Object item : list) {
                copy.add(maskSecrets(item));
            }
            return copy;
        }
        return value;
    }

    /** Post-generation assertions over the rendered project. */
    public static List<String> verify(Path out, Project project, Plan plan) throws IOException {
        List<String> problems = new ArrayList<>();
        Path rootPom = out.resolve("pom.xml");
        if (!Files.isRegularFile(rootPom)) {
            problems.add("根目录缺少 pom.xml");
            return problems;
        }
        String rootPomText = Files.readString(rootPom);
        for (String layer : LAYERS) {
            if (!rootPomText.contains("<module>" + layer + "</module>")) {
                problems.add("根 POM 缺少层模块：" + layer);
            }
        }
        Path appPom = out.resolve("application/pom.xml");
        String appText = Files.isRegularFile(appPom) ? Files.readString(appPom) : "";
        if (appText.isEmpty()) {
            problems.add("缺少 application/pom.xml");
        }
        for (String module : plan.modules()) {
            String artifact = artifactOf(module);
            String layer = layerOf(module);
            Path moduleDir = out.resolve(module);
            Path modulePom = moduleDir.resolve("pom.xml");
            if (!Files.isDirectory(moduleDir)) {
                problems.add("模块目录缺失：" + module);
            } else if (!Files.isRegularFile(modulePom)) {
                problems.add("模块 POM 缺失：" + module + "/pom.xml");
            } else {
                String modulePomText = Files.readString(modulePom);
                if (!modulePomText.contains("<artifactId>" + artifact + "</artifactId>")
                        || !modulePomText.contains("<artifactId>" + layer + "</artifactId>")) {
                    problems.add("模块 POM 坐标异常：" + module);
                }
            }
            if (!appText.isEmpty() && !appText.contains("<artifactId>" + artifact + "</artifactId>")) {
                problems.add("application/pom.xml 缺少模块依赖：" + artifact);
            }
            Path groupPom = out.resolve(layer).resolve("pom.xml");
            if (Files.isRegularFile(groupPom)
                    && !Files.readString(groupPom).contains("<module>" + artifact + "</module>")) {
                problems.add("分组 POM 缺少模块声明：" + module);
            }
        }
        for (Dep dep : plan.appDependencies()) {
            if (!appText.isEmpty() && !appText.contains("<artifactId>" + dep.artifactId() + "</artifactId>")) {
                problems.add("application/pom.xml 缺少应用依赖：" + dep.artifactId());
            }
        }

        String pkgPath = project.basePackage().replace('.', '/');
        List<String> foundations = plan.foundationOptions();
        if (foundations.contains("env-config")) {
            for (String app : APP_NAMES) {
                for (String env : List.of("dev", "prod")) {
                    Path yml = out.resolve("application/" + app
                            + "/src/main/resources/application-" + env + ".yml");
                    if (!Files.isRegularFile(yml)) {
                        problems.add("环境配置文件缺失：" + app + "/application-" + env + ".yml");
                    }
                }
            }
        }
        if (foundations.contains("cors")) {
            for (String app : APP_NAMES) {
                String side = "admin-web".equals(app) ? "admin" : "mobile";
                Path config = out.resolve("application/" + app + "/src/main/java/" + pkgPath
                        + "/application/" + side + "/config/CorsConfig.java");
                if (!Files.isRegularFile(config)) {
                    problems.add("CORS 配置缺失：" + app);
                }
            }
        }
        if (foundations.contains("openapi")) {
            Path config = out.resolve("application/admin-web/src/main/java/" + pkgPath
                    + "/application/admin/config/OpenApiConfig.java");
            if (!Files.isRegularFile(config)) {
                problems.add("OpenAPI 配置缺失");
            }
        }
        if (foundations.contains("structured-logging")) {
            for (String app : APP_NAMES) {
                Path yml = out.resolve("application/" + app + "/src/main/resources/application.yml");
                String text = Files.isRegularFile(yml) ? Files.readString(yml) : "";
                if (!text.contains("format:") || !text.contains("console: ecs")) {
                    problems.add("结构化日志配置缺失：" + app);
                }
            }
        }
        Path receiptFile = out.resolve(RECEIPT_FILE);
        if (!Files.isRegularFile(receiptFile, LinkOption.NOFOLLOW_LINKS)) {
            problems.add("生成回执缺失：" + RECEIPT_FILE);
        } else {
            try {
                Map<?, ?> receiptData = MAPPER.readValue(
                        Files.readString(receiptFile, StandardCharsets.UTF_8), Map.class);
                if (!"forge-generator".equals(receiptData.get("generator"))) {
                    problems.add("生成回执 generator 字段异常");
                }
                List<String> expectedFiles = collectEntries(project, plan).stream()
                        .map(Entry::output).toList();
                Object listedFiles = receiptData.get("files");
                if (!(listedFiles instanceof List<?> actual) || !actual.equals(expectedFiles)) {
                    problems.add("生成回执 files 与本次输出不一致");
                }
            } catch (RuntimeException exception) {
                problems.add("生成回执不是合法 JSON");
            }
        }
        for (Entry entry : collectEntries(project, plan)) {
            if (!entry.rendered()) {
                continue;
            }
            Path rendered = out.resolve(entry.output());
            if (!Files.isRegularFile(rendered)) {
                problems.add("生成文件缺失：" + entry.output());
                continue;
            }
            String text = Files.readString(rendered, StandardCharsets.UTF_8);
            if (text.contains("[=") || text.contains("[#") || text.contains("[/#")) {
                problems.add("模板标记未渲染：" + entry.output());
            }
        }
        return problems;
    }
}
