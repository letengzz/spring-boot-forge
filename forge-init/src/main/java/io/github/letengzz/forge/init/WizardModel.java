package io.github.letengzz.forge.init;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * Data contracts shared by the bootstrap engine and the wizard API.
 * Records keep the plan immutable and make JSON round-trips straightforward.
 */
public final class WizardModel {

    private WizardModel() {
    }

    public record Options(
            String version,
            Map<String, Map<String, Integer>> environmentDefaults,
            DataSource databaseDefaults,
            List<Group> groups,
            List<Rule> rules) {
    }

    /** Default datasource used when a persistence option is selected. */
    public record DataSource(
            String url,
            String username,
            String password,
            String driver) {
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
            List<Dep> appDeps,
            String config,
            List<String> files) {

        public List<Dep> safeDeps() {
            return deps == null ? List.of() : deps;
        }

        public List<Dep> safeAppDeps() {
            return appDeps == null ? List.of() : appDeps;
        }

        public List<String> safeFiles() {
            return files == null ? List.of() : files;
        }
    }

    public record Dep(
            String groupId,
            String artifactId,
            String version,
            String scope) {
    }

    public record Rule(
            Map<String, String> when,
            String level,
            String message) {
    }

    public record RuleHit(String level, String message) {
    }

    /** The resolved change plan. Nothing is written until this object is complete. */
    public record Plan(
            List<String> modules,
            List<Dep> managedDependencies,
            List<Dep> appDependencies,
            String configFragment,
            Map<String, String> envFragments,
            List<String> templateModules,
            List<String> templateFiles,
            List<RuleHit> ruleHits) {
    }

    public record InitResult(
            boolean ok,
            Plan plan,
            List<String> steps,
            String error) {
    }

    /** Receipt written after a successful initialization. */
    public record Receipt(
            String version,
            Map<String, Object> selection,
            Plan plan,
            String initializedAt) {
    }
}
