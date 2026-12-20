package io.github.letengzz.forge.generator;

import io.github.letengzz.forge.generator.GeneratorModel.DataSource;
import io.github.letengzz.forge.generator.GeneratorModel.GenerateResult;
import io.github.letengzz.forge.generator.GeneratorModel.Group;
import io.github.letengzz.forge.generator.GeneratorModel.Option;
import io.github.letengzz.forge.generator.GeneratorModel.Options;
import io.github.letengzz.forge.generator.GeneratorModel.Project;
import io.github.letengzz.forge.generator.GeneratorModel.ProjectDefaults;
import io.github.letengzz.forge.generator.GeneratorModel.RuleHit;
import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/**
 * Entry point for the FreeMarker generator. Without arguments (or with
 * {@code --web}) it starts the local browser UI; otherwise it runs as a CLI
 * supporting a JSON selection file, defaults, or interactive questions.
 */
public final class GeneratorCli {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final int DEFAULT_WEB_PORT = 8090;

    private static final String USAGE = """
            forge-generator — FreeMarker 项目生成器（Spring Boot 4 四层骨架）

            用法：
              java -jar forge-generator.jar [选项]

            默认行为：
              不带参数或指定 --web 时启动浏览器页面（仅监听 127.0.0.1）
              指定 --selection / --defaults 或其它生成参数时走命令行
              只指定 --out 等生成参数但未给选择时进入交互问答

            选项：
              --web, --serve        启动 Web 页面（默认端口 8090）
              --port <n>            Web 页面端口，默认 8090（需与 --web 同用）
              --no-open             启动 Web 页面时不自动打开浏览器
              --interactive         强制使用命令行交互问答
              --selection <file>    选择文件（JSON）
              --defaults            使用全部默认值，不进入交互
              --out <dir>           输出目录（默认 ./<项目名>）
              --project <name>      项目名，默认 forge（根 artifactId 为 <name>-parent）
              --group <groupId>     groupId，默认 io.github.letengzz
              --package <pkg>       基础包名，默认 <groupId>.<项目名>（规范化为合法包段）
              --version <ver>       项目版本，默认 0.0.1-SNAPSHOT
              --java <ver>          Java 版本，默认 25
              --boot <ver>          Spring Boot 版本，默认 4.2.1
              --force               输出目录非空时覆盖同名文件
              --dry-run             只打印计划，不写入任何文件
              --list                列出候选清单
              --help                显示本帮助

            选择文件示例：
              {
                "cache": "redis",
                "security": "sa-token",
                "persistence": "jpa",
                "foundation": ["env-config", "cors", "openapi", "structured-logging"],
                "environments": {
                  "dev": {
                    "ports": {"admin-web": 8080, "mobile-api": 8081},
                    "datasource": {"url": "jdbc:h2:mem:dev;DB_CLOSE_DELAY=-1",
                                    "username": "sa", "password": "", "driver": "org.h2.Driver"}
                  }
                }
              }
            """;

    private GeneratorCli() {
    }

    public static void main(String[] args) {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        int code = run(args, in, System.out, System.err);
        if (code != 0) {
            System.exit(code);
        }
    }

    /** Testable entry point; never calls System.exit. */
    public static int run(String[] args, BufferedReader in, PrintStream out, PrintStream err) {
        try {
            return execute(args, in, out, err);
        } catch (Exception exception) {
            err.println("错误：" + exception.getMessage());
            return 1;
        }
    }

    private static int execute(String[] args, BufferedReader in, PrintStream out, PrintStream err)
            throws IOException {
        Map<String, String> overrides = new LinkedHashMap<>();
        String selectionFile = null;
        String outDir = null;
        boolean list = false;
        boolean defaults = false;
        boolean force = false;
        boolean dryRun = false;
        boolean explicitWeb = false;
        boolean noOpen = false;
        boolean interactiveFlag = false;
        Integer port = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--web", "--serve" -> explicitWeb = true;
                case "--interactive" -> interactiveFlag = true;
                case "--no-open" -> noOpen = true;
                case "--port" -> port = parsePort(value(args, ++i, "--port"));
                case "--list" -> list = true;
                case "--defaults" -> defaults = true;
                case "--force" -> force = true;
                case "--dry-run" -> dryRun = true;
                case "--help", "-h" -> {
                    out.println(USAGE);
                    return 0;
                }
                case "--selection" -> selectionFile = value(args, ++i, "--selection");
                case "--out" -> outDir = value(args, ++i, "--out");
                case "--project", "--name" -> overrides.put("name", value(args, ++i, args[i - 1]));
                case "--group" -> overrides.put("groupId", value(args, ++i, "--group"));
                case "--package" -> overrides.put("basePackage", value(args, ++i, "--package"));
                case "--version" -> overrides.put("version", value(args, ++i, "--version"));
                case "--java" -> overrides.put("javaVersion", value(args, ++i, "--java"));
                case "--boot" -> overrides.put("springBootVersion", value(args, ++i, "--boot"));
                default -> throw new IllegalArgumentException("未知参数：" + args[i] + "（--help 查看用法）");
            }
        }
        boolean web = explicitWeb || args.length == 0;
        if (explicitWeb && interactiveFlag) {
            throw new IllegalArgumentException("Web 模式不能与 --interactive 同时使用");
        }
        if (noOpen && !web) {
            throw new IllegalArgumentException("--no-open 只能与 --web / --serve 一起使用");
        }
        if (port != null && !web) {
            throw new IllegalArgumentException("--port 只能与 --web / --serve 一起使用");
        }
        if (web && args.length > 0
                && (selectionFile != null || defaults || outDir != null || force || dryRun || list
                        || !overrides.isEmpty() || interactiveFlag)) {
            throw new IllegalArgumentException(
                    "Web 模式不能与 --selection / --defaults / --out 等命令行生成参数同时使用");
        }
        int inputModes = (selectionFile != null ? 1 : 0) + (defaults ? 1 : 0) + (interactiveFlag ? 1 : 0);
        if (inputModes > 1) {
            throw new IllegalArgumentException("--selection、--defaults、--interactive 不能同时使用");
        }

        Options options = GeneratorEngine.loadOptions();
        if (list) {
            printCatalog(options, out);
            return 0;
        }
        if (web) {
            return runWeb(options, port == null ? DEFAULT_WEB_PORT : port, noOpen, out);
        }

        Map<String, Object> raw;
        if (selectionFile != null) {
            raw = readSelection(Path.of(selectionFile));
        } else if (defaults) {
            raw = Map.of();
        } else {
            raw = interactive(options, overrides, in, out);
        }
        Map<String, Object> selection = GeneratorEngine.normalize(options, raw);
        Project project = GeneratorEngine.resolveProject(options, raw, overrides);

        Path output = outDir != null ? Path.of(outDir) : Path.of(project.name());
        GenerateResult result =
                GeneratorEngine.generate(project, options, selection, output, force, dryRun);

        for (String step : result.steps()) {
            out.println("  " + step);
        }
        if (dryRun && result.ok()) {
            for (String file : result.files()) {
                out.println("  · " + file);
            }
        }
        if (!result.ok()) {
            err.println("失败：" + result.error());
            return 1;
        }
        if (result.plan() != null) {
            for (RuleHit hit : result.plan().ruleHits()) {
                out.println("[" + hit.level() + "] " + hit.message());
            }
        }
        if (dryRun) {
            out.println("预演完成，未写入任何文件。");
        } else {
            out.println();
            out.println("生成完成：" + result.output().toAbsolutePath().normalize());
            out.println("下一步：");
            out.println("  cd " + result.output().toAbsolutePath().normalize());
            out.println("  ./mvnw clean verify");
            out.println("  ./mvnw -pl application/admin-web spring-boot:run");
        }
        return 0;
    }

    private static int runWeb(Options options, int port, boolean noOpen, PrintStream out) throws IOException {
        GeneratorServer server = GeneratorServer.start(options, port);
        String url = server.baseUri().toString();
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "forge-generator-shutdown"));
        out.println("forge-generator 页面已启动：" + url);
        out.println("按 Ctrl+C 停止服务。");
        out.flush();
        if (!noOpen) {
            openBrowser(url);
        }
        try {
            new CountDownLatch(1).await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            server.close();
        }
        return 0;
    }

    private static void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception ignored) {
            // 无图形环境或浏览器不可用：URL 已打印在控制台。
        }
    }

    private static int parsePort(String raw) {
        try {
            int parsed = Integer.parseInt(raw.trim());
            if (parsed < 1 || parsed > 65535) {
                throw new IllegalArgumentException("端口需在 1-65535 之间：" + raw);
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("端口非法：" + raw);
        }
    }

    private static String value(String[] args, int index, String flag) {
        if (index >= args.length) {
            throw new IllegalArgumentException(flag + " 缺少取值");
        }
        return args[index];
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readSelection(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("选择文件不存在：" + file);
        }
        return MAPPER.readValue(Files.readString(file), Map.class);
    }

    private static void printCatalog(Options options, PrintStream out) {
        out.println("候选清单（options v" + options.version() + "）");
        for (Group group : options.groups()) {
            out.println();
            out.println("[" + group.label() + "] key=" + group.key()
                    + (group.multiple() ? " 多选" : " 单选")
                    + " 默认=" + group.defaultValue());
            out.println("  " + group.desc());
            for (Option option : group.options()) {
                out.println("  - " + option.value() + "：" + option.label() + " — " + option.desc()
                        + (option.module() == null ? "" : " → " + option.module()));
            }
        }
        if (options.environmentDefaults() != null) {
            out.println();
            out.println("默认端口：" + options.environmentDefaults());
        }
        if (options.databaseDefaults() != null) {
            out.println("默认数据源：" + options.databaseDefaults());
        }
    }

    private static Map<String, Object> interactive(
            Options options, Map<String, String> overrides, BufferedReader in, PrintStream out)
            throws IOException {
        ProjectDefaults defaults = options.projectDefaults();
        out.println("=== 项目坐标（回车使用默认值） ===");
        String name = prompt(in, out, "项目名", overrides.getOrDefault("name", defaults.name()));
        String groupId = prompt(in, out, "groupId", overrides.getOrDefault("groupId", defaults.groupId()));
        String defaultPackage = overrides.getOrDefault(
                "basePackage", GeneratorEngine.defaultBasePackage(groupId, name));
        String basePackage = prompt(in, out, "基础包名", defaultPackage);

        Map<String, Object> raw = new LinkedHashMap<>();
        Map<String, Object> project = new LinkedHashMap<>();
        project.put("name", name);
        project.put("groupId", groupId);
        project.put("package", basePackage);
        raw.put("project", project);

        for (Group group : options.groups()) {
            raw.put(group.key(), askGroup(group, in, out));
        }

        out.println();
        out.println("=== 环境配置（dev/prod 端口与数据源） ===");
        String customize = prompt(in, out, "是否自定义端口与数据源？(y/N)", "n");
        if (customize.equalsIgnoreCase("y") || customize.equalsIgnoreCase("yes")) {
            Map<String, Object> environments = new LinkedHashMap<>();
            Map<String, Map<String, Integer>> portDefaults = options.environmentDefaults();
            DataSource dataSourceDefaults = options.databaseDefaults() == null
                    ? new DataSource("jdbc:h2:mem:forge;DB_CLOSE_DELAY=-1", "sa", "", "org.h2.Driver")
                    : options.databaseDefaults();
            boolean hasPersistence = !"none".equals(raw.get("persistence"));
            for (String env : List.of("dev", "prod")) {
                Map<String, Object> envMap = new LinkedHashMap<>();
                Map<String, Integer> fallback = portDefaults.getOrDefault(env, Map.of());
                Map<String, Object> ports = new LinkedHashMap<>();
                ports.put("admin-web", intPrompt(in, out, env + " admin-web 端口",
                        fallback.getOrDefault("admin-web", 8080)));
                ports.put("mobile-api", intPrompt(in, out, env + " mobile-api 端口",
                        fallback.getOrDefault("mobile-api", 8081)));
                envMap.put("ports", ports);
                if (hasPersistence) {
                    Map<String, Object> database = new LinkedHashMap<>();
                    database.put("url", prompt(in, out, env + " 数据源 URL", dataSourceDefaults.url()));
                    database.put("username", prompt(in, out, env + " 数据源用户名", dataSourceDefaults.username()));
                    database.put("password", promptSecret(in, out, env + " 数据源密码", dataSourceDefaults.password()));
                    database.put("driver", prompt(in, out, env + " 数据源驱动", dataSourceDefaults.driver()));
                    envMap.put("datasource", database);
                }
                environments.put(env, envMap);
            }
            raw.put("environments", environments);
        }
        return raw;
    }

    private static Object askGroup(Group group, BufferedReader in, PrintStream out) throws IOException {
        out.println();
        out.println("=== " + group.label() + "（" + (group.multiple() ? "多选" : "单选") + "）===");
        out.println("  " + group.desc());
        List<Option> options = group.options();
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            out.printf("  %d) %s — %s%s%n", i + 1, option.label(), option.desc(),
                    option.module() == null ? "" : " → " + option.module());
        }
        String defaultAnswer = defaultAnswer(group);
        while (true) {
            String answer = prompt(in, out, "选择（编号"
                    + (group.multiple() ? "，逗号分隔" : "") + "）", defaultAnswer);
            try {
                if (group.multiple()) {
                    List<String> chosen = new ArrayList<>();
                    for (String part : answer.split(",")) {
                        int index = parseIndex(part, options.size());
                        String chosenValue = options.get(index).value();
                        if (!chosen.contains(chosenValue)) {
                            chosen.add(chosenValue);
                        }
                    }
                    return chosen;
                }
                return options.get(parseIndex(answer, options.size())).value();
            } catch (IllegalArgumentException exception) {
                out.println("输入无效：" + exception.getMessage());
            }
        }
    }

    private static String defaultAnswer(Group group) {
        List<Option> options = group.options();
        if (group.multiple()) {
            List<String> values = group.defaultValue() instanceof List<?> list
                    ? list.stream().map(String::valueOf).toList()
                    : List.of(String.valueOf(group.defaultValue()));
            return options.stream()
                    .filter(option -> values.contains(option.value()))
                    .map(option -> String.valueOf(options.indexOf(option) + 1))
                    .collect(Collectors.joining(","));
        }
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).value().equals(group.defaultValue())) {
                return String.valueOf(i + 1);
            }
        }
        return "1";
    }

    private static int parseIndex(String raw, int size) {
        int number;
        try {
            number = Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("不是有效编号：" + raw);
        }
        if (number < 1 || number > size) {
            throw new IllegalArgumentException("编号超出范围：" + raw);
        }
        return number - 1;
    }

    private static String prompt(BufferedReader in, PrintStream out, String label, String defaultValue)
            throws IOException {
        out.print(label + " [" + defaultValue + "]: ");
        out.flush();
        String line = in.readLine();
        if (line == null) {
            throw new IllegalArgumentException("交互输入已结束；请使用 --selection <file> 或 --defaults");
        }
        String trimmed = line.trim();
        return trimmed.isEmpty() ? defaultValue : trimmed;
    }

    /** Password prompt: hidden when a real console is attached, readable fallback when piped. */
    private static String promptSecret(
            BufferedReader in, PrintStream out, String label, String defaultValue) throws IOException {
        Console console = System.console();
        if (console != null) {
            out.print(label + (defaultValue == null || defaultValue.isEmpty()
                    ? "" : " [留空使用默认值]") + ": ");
            out.flush();
            char[] chars = console.readPassword();
            if (chars == null) {
                throw new IllegalArgumentException("交互输入已结束；请使用 --selection <file> 或 --defaults");
            }
            try {
                String value = new String(chars);
                return value.isEmpty() ? defaultValue : value;
            } finally {
                java.util.Arrays.fill(chars, '\0');
            }
        }
        out.println("（当前不是交互终端，密码输入会回显；建议改用环境变量或 --selection 文件）");
        return prompt(in, out, label, defaultValue);
    }

    private static int intPrompt(BufferedReader in, PrintStream out, String label, int defaultValue)
            throws IOException {
        while (true) {
            String answer = prompt(in, out, label, String.valueOf(defaultValue));
            try {
                int port = Integer.parseInt(answer);
                if (port < 1 || port > 65535) {
                    throw new IllegalArgumentException("端口需在 1-65535 之间");
                }
                return port;
            } catch (IllegalArgumentException exception) {
                out.println("输入无效：" + exception.getMessage());
            }
        }
    }
}
