package io.github.letengzz.forge.generator;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Data contracts for the FreeMarker-based project generator. Records keep the
 * plan immutable; the template model itself is built as plain maps so
 * FreeMarker does not need to introspect Java records.
 */
public final class GeneratorModel {

    private GeneratorModel() {
    }

    public record Options(
            String version,
            ProjectDefaults projectDefaults,
            Map<String, Map<String, Integer>> environmentDefaults,
            DataSource databaseDefaults,
            List<Group> groups,
            List<Rule> rules) {
    }

    public record ProjectDefaults(
            String name,
            String groupId,
            String version,
            String javaVersion,
            String springBootVersion) {
    }

    /** Default datasource used when a persistence option is selected. */
    public record DataSource(String url, String username, String password, String driver) {
    }

    public record Group(
            String key,
            String label,
            boolean multiple,
            @JsonProperty("default") Object defaultValue,
            String desc,
            List<Option> options) {
    }

    public record Option(
            String value,
            String label,
            String desc,
            String module,
            List<Dep> deps,
            List<Dep> appDeps) {

        public List<Dep> safeDeps() {
            return deps == null ? List.of() : deps;
        }

        public List<Dep> safeAppDeps() {
            return appDeps == null ? List.of() : appDeps;
        }
    }

    public record Dep(String groupId, String artifactId, String version, String scope) {
    }

    public record Rule(Map<String, String> when, String level, String message) {
    }

    public record RuleHit(String level, String message) {
    }

    /** Resolved project coordinates and template variables. */
    public record Project(
            String name,
            String groupId,
            String basePackage,
            String version,
            String javaVersion,
            String springBootVersion) {
    }

    /** Resolved generation plan. Nothing is written until this object is complete. */
    public record Plan(
            List<String> modules,
            List<Dep> managedDependencies,
            List<Dep> appDependencies,
            List<String> foundationOptions,
            List<RuleHit> ruleHits,
            Map<String, Object> selection) {
    }

    public record GenerateResult(
            boolean ok,
            Project project,
            Plan plan,
            List<String> steps,
            String error,
            Path output,
            List<String> files) {
    }
}
