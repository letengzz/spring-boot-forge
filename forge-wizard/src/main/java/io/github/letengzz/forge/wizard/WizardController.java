package io.github.letengzz.forge.wizard;

import io.github.letengzz.forge.init.WizardEngine;
import io.github.letengzz.forge.init.WizardModel.Options;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** Four endpoints analogous to nuxt-shuttle's schema / plan / init / status. */
@RestController
public class WizardController {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private final WizardSession session;
    private final Path root = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();

    public WizardController(WizardSession session) {
        this.session = session;
    }

    @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
    public String page() throws IOException {
        String html = Files.readString(root.resolve("forge-wizard/src/main/resources/wizard/index.html"));
        return html.replace("__WIZARD_TOKEN__", session.token());
    }

    @GetMapping("/api/wizard/schema")
    public String schema() throws IOException {
        return Files.readString(root.resolve("forge-init/options.json"));
    }

    @PostMapping("/api/wizard/plan")
    public Map<String, Object> plan(@RequestBody Map<String, Object> selection) throws IOException {
        Options options = WizardEngine.loadOptions(root);
        Map<String, Object> normalized = WizardEngine.normalize(options, selection);
        var plan = WizardEngine.plan(options, normalized);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("modules", plan.modules());
        body.put("appDependencies", plan.appDependencies());
        body.put("configFragment", plan.configFragment());
        body.put("envFragments", plan.envFragments());
        body.put("templateFiles", plan.templateFiles());
        body.put("ruleHits", plan.ruleHits());
        return body;
    }

    @PostMapping("/api/wizard/init")
    public Map<String, Object> init(@RequestBody Map<String, Object> selection) throws IOException {
        Options options = WizardEngine.loadOptions(root);
        Map<String, Object> normalized = WizardEngine.normalize(options, selection);
        var result = WizardEngine.initialize(root, options, normalized, false);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.ok());
        body.put("steps", result.steps());
        body.put("error", result.error());
        if (result.plan() != null) {
            body.put("modules", result.plan().modules());
        }
        return body;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> badSelection(IllegalArgumentException exception) {
        return Map.of("error", exception.getMessage());
    }

    @GetMapping("/api/wizard/status")
    public Map<String, Object> status() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("initialized", Files.exists(root.resolve("template.config.json")));
        body.put("locked", Files.exists(root.resolve("template.init.lock")));
        return body;
    }

}
