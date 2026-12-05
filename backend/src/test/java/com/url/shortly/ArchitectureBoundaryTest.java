package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Keeps the package-by-feature boundaries honest. No runtime behavior. */
class ArchitectureBoundaryTest {

    private static final Path ROOT = Path.of("src/main/java/com/url/shortly");
    private static final Pattern PACKAGE = Pattern.compile("^package ([a-z0-9.]+);");
    private static final Pattern IMPORT = Pattern.compile("^import com\\.url\\.shortly\\.([a-z0-9.]+)");
    private static final Set<String> FEATURES = Set.of(
            "identity", "links", "ads", "analytics", "subscriptions",
            "moderation", "admin", "audit");

    @Test
    @DisplayName("shared imports nothing from a feature package")
    void sharedImportsNoFeature() throws IOException {
        for (Source source : sources()) {
            if (!source.root.equals("shared")) {
                continue;
            }
            for (String target : source.imports) {
                for (String feature : FEATURES) {
                    assertThat(target)
                            .as("%s imports %s", source.path, target)
                            .doesNotStartWith(feature + ".");
                }
            }
        }
    }

    @Test
    @DisplayName("no other feature imports admin internals")
    void adminInternalsAreNotImportedByOtherFeatures() throws IOException {
        for (Source source : sources()) {
            if (FEATURES.contains(source.root) && !source.root.equals("admin")) {
                assertThat(source.imports)
                        .as("%s must not reach into admin internals", source.path)
                        .noneMatch(i -> i.startsWith("admin.")
                                && !i.startsWith("admin.service.")
                                && !i.startsWith("admin.dto.")
                                && !i.startsWith("admin.support."));
            }
        }
    }

    @Test
    @DisplayName("cross-feature imports only target service, support, enums or dto seams")
    void crossFeatureImportsUseSeams() throws IOException {
        for (Source source : sources()) {
            if (!FEATURES.contains(source.root)) {
                continue;
            }
            for (String target : source.imports) {
                String[] parts = target.split("\\.");
                if (!FEATURES.contains(parts[0]) || parts[0].equals(source.root)) {
                    continue;
                }
                String role = parts.length > 1 ? parts[1] : "";
                assertThat(role)
                        .as("%s imports %s", source.path, target)
                        .isIn("service", "support", "enums", "dto");
                assertThat(target)
                        .as("%s must not import another feature's implementation", source.path)
                        .doesNotContain(".service.impl.");
            }
        }
    }

    @Test
    @DisplayName("feature dependencies form a directed acyclic graph")
    void noFeatureCycles() throws IOException {
        Map<String, Set<String>> graph = new HashMap<>();
        for (Source source : sources()) {
            if (!FEATURES.contains(source.root)) {
                continue;
            }
            Set<String> targets = graph.computeIfAbsent(source.root, k -> new HashSet<>());
            for (String target : source.imports) {
                String[] parts = target.split("\\.");
                if (FEATURES.contains(parts[0]) && !parts[0].equals(source.root)) {
                    targets.add(parts[0]);
                }
            }
        }
        for (String feature : graph.keySet()) {
            assertNoCycle(feature, graph, new HashSet<>(), new ArrayList<>());
        }
    }

    @Test
    @DisplayName("declared packages match their feature folder")
    void packagesMatchFolders() throws IOException {
        for (Source source : sources()) {
            Path parent = ROOT.relativize(source.path).getParent();
            String expected = parent == null || parent.toString().isEmpty()
                    ? "com.url.shortly"
                    : "com.url.shortly." + parent.toString().replace('\\', '/').replace('/', '.');
            assertThat(source.declaredPackage)
                    .as("%s declares the wrong package", source.path)
                    .isEqualTo(expected);
        }
    }

    private static void assertNoCycle(String node, Map<String, Set<String>> graph,
                                      Set<String> visited, List<String> stack) {
        assertThat(stack).as("dependency cycle: %s", String.join(" -> ", stack))
                .doesNotContain(node);
        if (!visited.add(node)) {
            return;
        }
        stack.add(node);
        for (String next : graph.getOrDefault(node, Set.of())) {
            assertNoCycle(next, graph, visited, stack);
        }
        stack.remove(stack.size() - 1);
    }

    private static List<Source> sources() throws IOException {
        List<Source> result = new ArrayList<>();
        try (var paths = Files.walk(ROOT)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                String text = Files.readString(path);
                String declared = "";
                Set<String> imports = new HashSet<>();
                for (String line : text.lines().toList()) {
                    Matcher p = PACKAGE.matcher(line);
                    if (p.find()) {
                        declared = p.group(1);
                    }
                    Matcher i = IMPORT.matcher(line);
                    if (i.find()) {
                        imports.add(i.group(1));
                    }
                }
                String rel = ROOT.relativize(path).toString().replace('\\', '/');
                String root = rel.contains("/") ? rel.substring(0, rel.indexOf('/')) : "root";
                result.add(new Source(path, root, declared, imports));
            }
        }
        return result;
    }

    private record Source(Path path, String root, String declaredPackage, Set<String> imports) {
    }
}
