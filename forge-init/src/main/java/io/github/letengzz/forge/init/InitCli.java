package io.github.letengzz.forge.init;

import io.github.letengzz.forge.init.WizardModel.InitResult;
import io.github.letengzz.forge.init.WizardModel.Options;
import io.github.letengzz.forge.init.WizardModel.Plan;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * CLI entry point for the bootstrap engine. Usable before the wizard exists and
 * after it has been removed, which is why it lives in forge-init rather than in
 * the wizard module.
 */
public final class InitCli {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private InitCli() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Options options = WizardEngine.loadOptions(root);

        String selectionFile = null;
        boolean dryRun = false;
        boolean check = false;
        boolean rollback = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--selection" -> selectionFile = args[++i];
                case "--dry-run" -> dryRun = true;
                case "--check" -> check = true;
                case "--rollback" -> rollback = true;
                case "--help" -> {
                    usage();
                    return;
                }
                default -> throw new IllegalArgumentException("未知参数：" + args[i]);
            }
        }

        if (rollback) {
            Path snapshot = WizardEngine.rollback(root);
            System.out.println("已回滚到快照：" + root.relativize(snapshot));
            return;
        }
        if (check) {
            check(root);
            return;
        }
        if (selectionFile == null) {
            usage();
            throw new IllegalArgumentException("需要 --selection <file>");
        }

        Map<String, Object> raw = MAPPER.readValue(Files.readString(Path.of(selectionFile)), Map.class);
        Map<String, Object> selection = WizardEngine.normalize(options, raw);
        InitResult result = WizardEngine.initialize(root, options, selection, dryRun);
        for (String step : result.steps()) {
            System.out.println("  " + step);
        }
        if (!result.ok()) {
            System.err.println("失败：" + result.error());
            System.exit(1);
        }
        System.out.println(dryRun ? "预演完成，未写入任何文件。" : "初始化完成。");
    }

    private static void check(Path root) throws Exception {
        Path receiptFile = root.resolve("template.config.json");
        if (!Files.isRegularFile(receiptFile)) {
            System.out.println("未初始化：没有 template.config.json");
            return;
        }
        var receipt = MAPPER.readValue(Files.readString(receiptFile), WizardModel.Receipt.class);
        Options options = WizardEngine.loadOptions(root);
        Map<String, Object> selection = WizardEngine.normalize(options, receipt.selection());
        Plan expected = WizardEngine.plan(options, selection);
        var problems = WizardEngine.verify(root, expected);
        if (problems.isEmpty()) {
            System.out.println("漂移检测通过：" + problems.size() + " 项不一致");
        } else {
            System.out.println("漂移检测发现 " + problems.size() + " 项不一致：");
            problems.forEach(p -> System.out.println("  - " + p));
            System.exit(1);
        }
    }

    private static void usage() {
        System.out.println("""
                用法（在项目根目录执行）：
                  --selection <file>   选择文件 selection.json
                  --dry-run            预演，不写任何文件
                  --check              漂移检测
                  --rollback           回滚到最近一次快照
                """);
    }
}
