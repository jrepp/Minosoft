/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.guardrails;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Source-level structural guardrails with a debt ratchet.
 *
 * <p>Every rule measures each source file as a non-negative integer. A file passes when its measure does not exceed
 * the rule's limit, or the value recorded for it in the baseline of accepted, pre-existing debt. The baseline can be
 * tightened mechanically but never widened mechanically, so existing debt is tolerated while new debt is rejected.
 *
 * <p>The program deliberately has no dependencies and reads only source text, so the commit hook can launch it
 * straight from source without compiling the application.
 */
public final class Guardrails {
    static final String BASELINE_PATH = "guardrails/baseline.tsv";
    private static final int MAX_SOURCE_BYTES = 4 * 1024 * 1024;
    private static final int MAX_REPORTED_LINES = 5;
    private static final List<String> SOURCE_ROOTS = List.of(
        "src/main/java", "src/test/java", "src/integration-test", "src/benchmark", "render-contracts/src", "debug-core/src",
        "debug-server-fabric/src", "character-test-fabric/src", "util/play", "dev/canary-mod", "guardrails/src");

    private Guardrails() {
    }

    /** One scanned source file. {@code path} is repository-relative with forward slashes. */
    record SourceFile(String path, String packageName, List<String> lines) {
        boolean isTest() {
            return path.contains("/test/") || path.contains("/integration-test/") || path.contains("/benchmark/");
        }

        boolean isApplicationMain() {
            return path.startsWith("src/main/java/");
        }

        boolean inPackage(String prefix) {
            return packageName.equals(prefix) || packageName.startsWith(prefix + ".");
        }
    }

    /** A measurement of one file under one rule, with the first offending line numbers for the report. */
    record Finding(String rule, String path, int measure, List<Integer> lineNumbers) {
    }

    /** Measures a file. Implementations return zero when the file conforms. */
    @FunctionalInterface
    interface Measure {
        Finding apply(String rule, SourceFile file);
    }

    record Rule(String id, int limit, Predicate<SourceFile> scope, Measure measure, String principle, String remedy) {
    }

    record Outcome(List<String> violations, List<String> stale, Map<String, Integer> tightened) {
        boolean passed() {
            return violations.isEmpty();
        }
    }

    static List<Rule> rules() {
        Predicate<SourceFile> main = file -> !file.isTest();
        Predicate<SourceFile> appMain = SourceFile::isApplicationMain;
        return List.of(
            new Rule("layer.simulation-below-presentation", 0,
                appMain.and(file -> !file.inPackage("de.bixilon.minosoft.gui") && !file.inPackage("de.bixilon.minosoft.debug")
                    && !file.inPackage("de.bixilon.minosoft.modding") && !file.inPackage("de.bixilon.minosoft.main")
                    && !file.packageName().equals("de.bixilon.minosoft")),
                matchingLines(Pattern.compile("^import de\\.bixilon\\.minosoft\\.gui\\.")),
                "World, protocol, registry, physics and utility code is the simulation; it must run headless and must not know how it is drawn.",
                "Keep the data here and let the presentation layer observe it: expose state or an event, or pass an interface owned by this layer that gui implements."),
            new Rule("layer.mod-adapters-at-the-edge", 0,
                appMain.and(file -> !file.inPackage("de.bixilon.minosoft.modding")),
                matchingLines(Pattern.compile("^import de\\.bixilon\\.minosoft\\.modding\\.loader\\.(fabric|neoforge)\\.")),
                "External mod compatibility is an adapter layer. Engine code must not depend on one mod loader.",
                "Define a neutral hook, registry or event in the engine package and register the loader adapter against it from modding."),
            new Rule("backend.graphics-api-containment", 0,
                appMain.and(file -> !file.inPackage("de.bixilon.minosoft.gui.rendering.system.opengl")
                    && !file.inPackage("de.bixilon.minosoft.gui.rendering.system.window.glfw")),
                matchingLines(Pattern.compile("^import (static )?org\\.lwjgl\\.(opengl|glfw)\\.")),
                "Renderers describe work; only the render-system backend talks to OpenGL and GLFW. This keeps planning headless-testable and GPU work on instrumented, render-thread-owned boundaries.",
                "Add the operation to the render system abstraction (gui.rendering.system.base) and implement it in gui.rendering.system.opengl."),
            new Rule("module.render-contracts-purity", 0,
                main.and(file -> file.path().startsWith("render-contracts/")),
                matchingLines(Pattern.compile("^import (static )?(org\\.lwjgl|javafx|net\\.fabricmc|net\\.minecraft|com\\.mojang|io\\.netty|de\\.bixilon\\.minosoft\\.(data|protocol|modding|config|assets|input|main|gui\\.rendering\\.system))\\.")),
                "render-contracts holds GUI-independent graph, resource, generation and telemetry contracts. The application depends on it, never the reverse.",
                "Translate application objects into immutable contract values at the boundary in the application module."),
            new Rule("module.debug-core-purity", 0,
                main.and(file -> file.path().startsWith("debug-core/")),
                matchingLines(Pattern.compile("^import (static )?(org\\.lwjgl|javafx|net\\.fabricmc|net\\.minecraft|com\\.mojang|kotlin|de\\.bixilon\\.minosoft\\.(?!debug\\.))")),
                "debug-core owns debug wire and transport behaviour and is shared by the client, the Fabric server bridge and the play utility.",
                "Keep host-specific behaviour in the host module and register it as an operation through the debug-core registry."),
            new Rule("compat.neutral-engine-naming", 0,
                appMain.and(file -> !file.inPackage("de.bixilon.minosoft.modding") && !file.inPackage("de.bixilon.minosoft.gui.rendering.shader.pipeline")
                    && !file.inPackage("de.bixilon.minosoft.assets.model.skeletal.gecko")),
                matchingLines(Pattern.compile("(?i)(bliss|sodium|naturalist|tech[_-]?reborn|distant[_-]?horizons|geckolib|terralith|tectonic|mekanism|neoforge)|\\bIris[A-Z]|\\biris\\b")),
                "Engine code is written against capabilities, not brands. A mod or shader-pack name in neutral code is a special case that every other pack then has to work around.",
                "Name the capability (for example a material flag, LOD source or shader stage) in the engine, and map the specific mod onto it inside its adapter package."),
            new Rule("size.main-source-file", 800, main, lineCount(),
                "A file that keeps growing is a missing abstraction. Small units with one owner are reviewable, testable and safe for parallel work.",
                "Extract a cohesive type with its own focused test before adding behaviour. Do not split mechanically by line count."),
            new Rule("size.test-source-file", 1500, SourceFile::isTest, lineCount(),
                "Oversized test files hide which behaviour is covered and are slow to diagnose.",
                "Split by behaviour under test and share fixtures through a helper."),
            new Rule("hygiene.console-output", 0,
                main.and(file -> !file.path().startsWith("util/play/")),
                matchingLines(Pattern.compile("\\bSystem\\.(out|err)\\b|\\bprintStackTrace\\s*\\(|(?<![.\\w])println\\s*\\(")),
                "Diagnostics go through the logger or fixed-cost telemetry so they can be filtered, tested and kept off hot paths.",
                "Use the project Log facility, or return the information through the debug control plane."),
            new Rule("hygiene.suppressed-diagnostics", 0, main,
                matchingLines(Pattern.compile("@Suppress(Warnings)?\\s*\\(")),
                "Warnings are errors in every JVM project. A suppression hides a diagnostic instead of resolving it.",
                "Fix the cause. For an unchecked cast, validate at the trust boundary and keep the typed value."),
            new Rule("hygiene.jvm-assertions", 0, main,
                matchingLines(Pattern.compile("^\\s*assert[\\s(]")),
                "JVM assertions can be disabled in production builds.",
                "Use require for invalid input and check for invalid lifecycle state."),
            new Rule("hygiene.internal-jdk-access", 0, main,
                matchingLines(Pattern.compile("^import (static )?(sun\\.misc\\.Unsafe|jdk\\.internal\\.)")),
                "Unsafe and JDK-internal access breaks on current JDKs and bypasses bounds and lifetime checks.",
                "Use VarHandle, MemorySegment or a checked buffer."),
            new Rule("license.header", 0, file -> true,
                (rule, file) -> {
                    boolean present = file.lines().stream().limit(25).anyMatch(line -> line.contains("GNU General Public License"));
                    return new Finding(rule, file.path(), present ? 0 : 1, List.of(1));
                },
                "Every nontrivial source file carries the project GPL notice.",
                "Copy the nearest applicable notice and credit the actual author."));
    }

    private static Measure matchingLines(Pattern pattern) {
        return (rule, file) -> {
            int count = 0;
            List<Integer> lineNumbers = new ArrayList<>();
            for (int index = 0; index < file.lines().size(); index++) {
                String line = file.lines().get(index);
                if (isComment(line) || !pattern.matcher(line).find()) {
                    continue;
                }
                count++;
                if (lineNumbers.size() < MAX_REPORTED_LINES) {
                    lineNumbers.add(index + 1);
                }
            }
            return new Finding(rule, file.path(), count, List.copyOf(lineNumbers));
        };
    }

    private static Measure lineCount() {
        return (rule, file) -> new Finding(rule, file.path(), file.lines().size(), List.of());
    }

    private static boolean isComment(String line) {
        String trimmed = line.strip();
        return trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*");
    }

    static SourceFile parse(String path, String text) {
        List<String> lines = text.lines().toList();
        String packageName = lines.stream()
            .map(String::strip)
            .filter(line -> line.startsWith("package "))
            .map(line -> line.substring("package ".length()).replace(";", "").strip())
            .findFirst()
            .orElse("");
        return new SourceFile(path, packageName, lines);
    }

    static List<SourceFile> scan(Path root) {
        List<SourceFile> files = new ArrayList<>();
        for (String sourceRoot : SOURCE_ROOTS) {
            Path directory = root.resolve(sourceRoot);
            if (!Files.isDirectory(directory)) {
                continue;
            }
            try (Stream<Path> paths = Files.walk(directory)) {
                paths.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".kt") || path.toString().endsWith(".java"))
                    .filter(path -> !root.relativize(path).toString().replace('\\', '/').contains("/build/"))
                    .sorted()
                    .forEach(path -> files.add(read(root, path)));
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }
        return files;
    }

    private static SourceFile read(Path root, Path path) {
        try {
            if (Files.size(path) > MAX_SOURCE_BYTES) {
                throw new IllegalStateException("Source file exceeds the " + MAX_SOURCE_BYTES + " byte scan bound: " + path);
            }
            return parse(root.relativize(path).toString().replace('\\', '/'), Files.readString(path, StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /** Baseline entries keyed by {@code rule<TAB>path}. */
    static Map<String, Integer> parseBaseline(List<String> lines) {
        Map<String, Integer> baseline = new TreeMap<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            if (fields.length != 3) {
                throw new IllegalArgumentException("Malformed baseline line (expected rule<TAB>path<TAB>value): " + line);
            }
            int value = Integer.parseInt(fields[2].strip());
            if (value < 0 || baseline.putIfAbsent(fields[0] + "\t" + fields[1], value) != null) {
                throw new IllegalArgumentException("Negative or duplicate baseline entry: " + line);
            }
        }
        return baseline;
    }

    static Outcome evaluate(List<Rule> rules, List<SourceFile> files, Map<String, Integer> baseline) {
        List<String> violations = new ArrayList<>();
        List<String> stale = new ArrayList<>();
        Map<String, Integer> tightened = new TreeMap<>();
        Map<String, Integer> unseen = new TreeMap<>(baseline);
        for (Rule rule : rules) {
            List<String> ruleViolations = new ArrayList<>();
            for (SourceFile file : files) {
                if (!rule.scope().test(file)) {
                    continue;
                }
                Finding finding = rule.measure().apply(rule.id(), file);
                String key = rule.id() + "\t" + file.path();
                Integer accepted = unseen.remove(key);
                int allowed = accepted == null ? rule.limit() : Math.max(accepted, rule.limit());
                if (finding.measure() > allowed) {
                    ruleViolations.add("  " + file.path() + locations(finding) + "  measured " + finding.measure()
                        + ", allowed " + allowed + (accepted == null ? "" : " (accepted debt)"));
                } else if (accepted != null && finding.measure() < accepted) {
                    stale.add(key.replace("\t", "  ") + "  " + accepted + " -> " + finding.measure());
                }
                if (accepted != null && finding.measure() > rule.limit()) {
                    tightened.put(key, Math.min(accepted, finding.measure()));
                }
            }
            if (!ruleViolations.isEmpty()) {
                violations.add("[" + rule.id() + "] " + rule.principle() + "\n  Fix: " + rule.remedy() + "\n"
                    + String.join("\n", ruleViolations));
            }
        }
        unseen.keySet().forEach(key -> stale.add(key.replace("\t", "  ") + "  no longer applies"));
        return new Outcome(List.copyOf(violations), List.copyOf(stale), tightened);
    }

    private static String locations(Finding finding) {
        if (finding.lineNumbers().isEmpty()) {
            return "";
        }
        return ":" + String.join(",", finding.lineNumbers().stream().map(String::valueOf).toList());
    }

    static List<String> formatBaseline(Map<String, Integer> baseline) {
        List<String> lines = new ArrayList<>();
        lines.add("# Copyright (C) 2026 Jacob Repp");
        lines.add("#");
        lines.add("# Accepted structural debt: rule<TAB>path<TAB>measure. See doc/agents/guides/guardrails.md.");
        lines.add("# This file only shrinks. `--tighten` rewrites it; never add or raise an entry to make a commit pass.");
        baseline.forEach((key, value) -> lines.add(key + "\t" + value));
        return lines;
    }

    static int run(Path root, List<String> arguments, PrintStream out) throws IOException {
        int structural = runStructural(root, arguments, out);
        return arguments.contains("--report") ? structural : Math.max(structural, ComplianceMatrices.run(root, out));
    }

    private static int runStructural(Path root, List<String> arguments, PrintStream out) throws IOException {
        Path baselineFile = root.resolve(BASELINE_PATH);
        List<Rule> rules = rules();
        List<SourceFile> files = scan(root);
        if (arguments.contains("--report")) {
            Map<String, Integer> all = new TreeMap<>();
            for (Rule rule : rules) {
                for (SourceFile file : files) {
                    if (rule.scope().test(file)) {
                        int measure = rule.measure().apply(rule.id(), file).measure();
                        if (measure > rule.limit()) {
                            all.put(rule.id() + "\t" + file.path(), measure);
                        }
                    }
                }
            }
            formatBaseline(all).forEach(out::println);
            return 0;
        }
        Map<String, Integer> baseline = Files.exists(baselineFile)
            ? parseBaseline(Files.readAllLines(baselineFile, StandardCharsets.UTF_8)) : Map.of();
        Outcome outcome = evaluate(rules, files, baseline);
        if (arguments.contains("--tighten")) {
            if (!outcome.passed()) {
                out.println("guardrails: refusing to tighten the baseline while violations exist.");
            } else {
                Files.write(baselineFile, formatBaseline(outcome.tightened()), StandardCharsets.UTF_8);
                out.println("guardrails: baseline tightened to " + outcome.tightened().size() + " entries.");
                return 0;
            }
        }
        if (!outcome.stale().isEmpty()) {
            out.println("guardrails: " + outcome.stale().size() + " accepted-debt entries improved. Lock the gain in with"
                + " `./dev/guardrails.sh --tighten` and commit " + BASELINE_PATH + ".");
            if (arguments.contains("--verbose")) {
                outcome.stale().forEach(entry -> out.println("  " + entry));
            }
        }
        if (outcome.passed()) {
            out.println("guardrails: " + files.size() + " source files conform to " + rules.size() + " rules ("
                + baseline.size() + " accepted-debt entries).");
            return 0;
        }
        out.println("guardrails: structural rules violated.\n");
        outcome.violations().forEach(violation -> out.println(violation + "\n"));
        out.println("Change the design, not the baseline. Rules, rationale and the exception process are in"
            + " doc/agents/guides/guardrails.md.");
        return 1;
    }

    public static void main(String[] arguments) throws IOException {
        Path root = Path.of("").toAbsolutePath().normalize();
        while (root != null && !Files.exists(root.resolve("settings.gradle.kts"))) {
            root = root.getParent();
        }
        if (root == null) {
            throw new IllegalStateException("Run guardrails from inside the Minosoft repository.");
        }
        System.exit(run(root, List.of(arguments), System.out));
    }
}
