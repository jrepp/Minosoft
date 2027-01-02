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
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates the mod compliance matrices under {@code modpacks/compliance} against the pack definitions.
 *
 * <p>The matrices are hand-maintained claims. This check does not judge whether a claim is true; it proves that every
 * row is well formed, uses the documented vocabulary, names packs and evidence that exist, and that every artifact a
 * pack pins has a row in the matrix family that judges it. The conventions are documented in
 * {@code modpacks/README.md}.
 */
public final class ComplianceMatrices {
    static final String MODPACKS_PATH = "modpacks";
    static final String MATRICES_PATH = MODPACKS_PATH + "/compliance";
    static final int MAX_MATRIX_BYTES = 256 * 1024;
    static final int MAX_LADDER_BYTES = 1024 * 1024;
    static final int MAX_ROWS = 512;
    static final int MAX_FIELD_CHARS = 512;
    static final int MAX_CELL_ENTRIES = 16;
    static final int MAX_PACKS = 256;
    static final int MAX_PINS_PER_DIRECTORY = 1024;

    static final List<String> STATUS_VALUES = List.of("ready", "adapted", "partial", "blocked", "none", "n/a");
    static final List<String> CAPSTONE_VALUES = List.of("required", "optional", "candidate", "deferred", "out");
    private static final List<String> LEADING_COLUMNS = List.of("name", "version", "packs", "capstone");
    private static final List<String> TRAILING_COLUMNS = List.of("next_gap", "evidence");
    private static final int PACKS_COLUMN = 2;
    private static final int CAPSTONE_COLUMN = 3;
    private static final String PIN_SUFFIX = ".pw.toml";
    private static final List<String> PIN_DIRECTORIES = List.of("mods", "resourcepacks", "shaderpacks");

    private static final String SEGMENT = "[A-Za-z0-9][A-Za-z0-9._+-]*";
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9._+-]*");
    private static final Pattern RELATIVE_PATH = Pattern.compile(SEGMENT + "(/" + SEGMENT + ")*/?");
    private static final String RUNG = "[0-9]+(\\.[0-9]+)?";
    private static final String RUNG_RANGE = RUNG + "(-" + RUNG + ")?";
    private static final Pattern RUNGS = Pattern.compile(RUNG_RANGE + "(," + RUNG_RANGE + ")*");

    private static final String PRINCIPLE = "A compliance matrix cell is a claim that readers and the capstone plan rely on."
        + " A row that names a missing pack, cites missing evidence or uses a private vocabulary cannot be checked, and a"
        + " pinned artifact without a row is an unstated claim.";
    private static final String REMEDY = "Correct the row, or add the missing row with `none` cells, capstone `optional` and"
        + " next_gap `Not yet assessed`. Conventions: modpacks/README.md#compliance-matrices.";

    /**
     * One matrix file. {@code surfaces} are its status columns; {@code pinDirectories} are the pack subdirectories whose
     * pinned artifacts this family judges.
     */
    record Family(String file, List<String> surfaces, List<String> pinDirectories) {
        List<String> header() {
            List<String> header = new ArrayList<>(LEADING_COLUMNS);
            header.addAll(surfaces);
            header.addAll(TRAILING_COLUMNS);
            return List.copyOf(header);
        }
    }

    static final List<Family> FAMILIES = List.of(
        new Family("client-mods.tsv",
            List.of("resolve", "adapter", "render_hooks", "interface", "network", "upstream_parity", "reload"),
            List.of("mods")),
        new Family("content.tsv",
            List.of("resolve", "registry", "blocks_items", "entities", "models_textures", "sounds", "recipes_loot", "worldgen",
                "gameplay", "reload"),
            List.of("mods", "resourcepacks")),
        new Family("shader-packs.tsv",
            List.of("pinned", "ingest", "compile", "terrain_lighting", "shadows", "water", "sky_clouds", "entities_hand",
                "distant_terrain", "temporal_stability", "performance", "options_baseline"),
            List.of("shaderpacks")),
        new Family("server.tsv",
            List.of("installs", "loads", "worldgen_data", "registry_sync", "payloads", "simulation", "persistence",
                "isolated_instance"),
            List.of("mods")));

    /** The result of one validation. {@code rows} and {@code pinned} count what was checked, for the summary line. */
    record Outcome(List<String> violations, int rows, int pinned) {
        boolean passed() {
            return violations.isEmpty();
        }
    }

    /** A well-formed row: where it is, and the packs it claims to cover. */
    private record Row(String location, Set<String> packs) {
    }

    private ComplianceMatrices() {
    }

    static Outcome validate(Path root) {
        return new Validation(root.toAbsolutePath().normalize()).validate();
    }

    static int run(Path root, PrintStream out) {
        Outcome outcome = validate(root);
        if (outcome.passed()) {
            out.println("guardrails: " + FAMILIES.size() + " compliance matrices conform (" + outcome.rows() + " rows, "
                + outcome.pinned() + " pinned artifacts covered).");
            return 0;
        }
        out.println("guardrails: compliance matrices violated.\n");
        out.println("[data.compliance-matrices] " + PRINCIPLE + "\n  Fix: " + REMEDY);
        outcome.violations().forEach(violation -> out.println("  " + violation));
        out.println();
        return 1;
    }

    /** The state of one validation pass over one repository root. */
    private static final class Validation {
        private final Path root;
        private final List<String> violations = new ArrayList<>();
        private final Map<String, Map<String, Row>> rowsByFile = new LinkedHashMap<>();
        private final Map<Path, Set<String>> rungsByLadder = new HashMap<>();
        private int rowCount;
        private int pinnedCount;

        Validation(Path root) {
            this.root = root;
        }

        Outcome validate() {
            for (Family family : FAMILIES) {
                rowsByFile.put(family.file(), readMatrix(family));
            }
            checkCoverage();
            return new Outcome(List.copyOf(violations), rowCount, pinnedCount);
        }

        private void violation(String location, String message) {
            violations.add(location + "  " + message);
        }

        /** Reads at most {@code maxBytes} of strict UTF-8, reporting anything else as a violation. */
        private Optional<String> readBounded(Path file, String label, int maxBytes) {
            byte[] bytes;
            try (InputStream input = Files.newInputStream(file)) {
                bytes = input.readNBytes(maxBytes + 1);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
            if (bytes.length > maxBytes) {
                violation(label, "exceeds the " + maxBytes + " byte bound");
                return Optional.empty();
            }
            try {
                return Optional.of(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
            } catch (CharacterCodingException error) {
                violation(label, "is not valid UTF-8");
                return Optional.empty();
            }
        }

        private Map<String, Row> readMatrix(Family family) {
            String label = MATRICES_PATH + "/" + family.file();
            Path file = root.resolve(MATRICES_PATH).resolve(family.file());
            Map<String, Row> rows = new LinkedHashMap<>();
            if (!Files.isRegularFile(file)) {
                violation(label, "matrix file is missing");
                return rows;
            }
            Optional<String> text = readBounded(file, label, MAX_MATRIX_BYTES);
            if (text.isEmpty()) {
                return rows;
            }
            List<String> header = family.header();
            List<String> lines = text.get().lines().toList();
            boolean headerSeen = false;
            int dataRows = 0;
            for (int index = 0; index < lines.size(); index++) {
                String line = lines.get(index);
                String location = label + ":" + (index + 1);
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                List<String> fields = List.of(line.split("\t", -1));
                if (!headerSeen) {
                    headerSeen = true;
                    if (!fields.equals(header)) {
                        violation(location, "unexpected header; expected: " + String.join(" ", header));
                    }
                    continue;
                }
                dataRows++;
                if (dataRows > MAX_ROWS) {
                    violation(location, "more than " + MAX_ROWS + " rows");
                    break;
                }
                checkRow(location, header, fields, rows);
            }
            if (!headerSeen) {
                violation(label, "has no header line");
            }
            rowCount += Math.min(dataRows, MAX_ROWS);
            return rows;
        }

        private void checkRow(String location, List<String> header, List<String> fields, Map<String, Row> rows) {
            if (fields.size() != header.size()) {
                violation(location, "expected " + header.size() + " tab-separated fields, found " + fields.size());
                return;
            }
            boolean wellFormed = true;
            for (int column = 0; column < fields.size(); column++) {
                String field = fields.get(column);
                if (field.isEmpty() || !field.equals(field.strip()) || field.length() > MAX_FIELD_CHARS) {
                    violation(location, "`" + header.get(column) + "` is empty, padded with whitespace or longer than "
                        + MAX_FIELD_CHARS + " characters");
                    wellFormed = false;
                }
            }
            if (!wellFormed) {
                return;
            }
            String name = fields.getFirst();
            if (!NAME.matcher(name).matches()) {
                violation(location, "name `" + name + "` is not a lower-case artifact id");
            }
            String capstone = fields.get(CAPSTONE_COLUMN);
            if (!CAPSTONE_VALUES.contains(capstone)) {
                violation(location, "capstone `" + capstone + "` is not one of " + String.join(", ", CAPSTONE_VALUES));
            }
            for (int column = LEADING_COLUMNS.size(); column < fields.size() - TRAILING_COLUMNS.size(); column++) {
                if (!STATUS_VALUES.contains(fields.get(column))) {
                    violation(location, "`" + header.get(column) + "` is `" + fields.get(column) + "`, not one of "
                        + String.join(", ", STATUS_VALUES));
                }
            }
            Set<String> packs = checkPacks(location, fields.get(PACKS_COLUMN));
            checkEvidence(location, fields.getLast());
            Row previous = rows.putIfAbsent(name, new Row(location, packs));
            if (previous != null) {
                violation(location, "duplicate name `" + name + "` (first at " + previous.location() + ")");
            }
        }

        /** Splits a semicolon-separated cell, reporting empty entries and unbounded lists. */
        private List<String> entries(String location, String column, String cell) {
            String[] parts = cell.split(";", -1);
            if (parts.length > MAX_CELL_ENTRIES) {
                violation(location, "`" + column + "` has more than " + MAX_CELL_ENTRIES + " entries");
                return List.of();
            }
            List<String> entries = new ArrayList<>();
            for (String part : parts) {
                String entry = part.strip();
                if (entry.isEmpty()) {
                    violation(location, "`" + column + "` has an empty entry");
                } else {
                    entries.add(entry);
                }
            }
            return List.copyOf(entries);
        }

        private boolean isPack(String name) {
            return !name.contains("/") && Files.isRegularFile(root.resolve(MODPACKS_PATH).resolve(name).resolve("pack.toml"));
        }

        /** Returns the pack names a row covers. Notes and repository paths are accepted but cover no pack. */
        private Set<String> checkPacks(String location, String cell) {
            Set<String> packs = new LinkedHashSet<>();
            for (String entry : entries(location, "packs", cell)) {
                if (entry.length() > 2 && entry.startsWith("(") && entry.endsWith(")")) {
                    continue;
                }
                if (!RELATIVE_PATH.matcher(entry).matches()) {
                    violation(location, "packs entry `" + entry + "` is not a pack name, a repository path or a (note)");
                } else if (isPack(entry)) {
                    if (!packs.add(entry)) {
                        violation(location, "packs entry `" + entry + "` is listed twice");
                    }
                } else if (!Files.exists(root.resolve(entry))) {
                    violation(location, "packs entry `" + entry + "` is neither a pack under " + MODPACKS_PATH
                        + "/ nor an existing repository path");
                }
            }
            return packs;
        }

        private void checkEvidence(String location, String cell) {
            for (String entry : entries(location, "evidence", cell)) {
                int colon = entry.indexOf(':');
                String path = colon < 0 ? entry : entry.substring(0, colon);
                if (!RELATIVE_PATH.matcher(path).matches()) {
                    violation(location, "evidence `" + entry + "` is not a relative path with optional `:rungs`");
                    continue;
                }
                Path target = root.resolve(MODPACKS_PATH).resolve(path);
                if (!Files.exists(target)) {
                    target = root.resolve(path);
                }
                if (!Files.exists(target)) {
                    violation(location, "evidence `" + path + "` exists neither under " + MODPACKS_PATH
                        + "/ nor at the repository root");
                } else if (colon >= 0) {
                    checkRungs(location, path, target, entry.substring(colon + 1));
                }
            }
        }

        private void checkRungs(String location, String path, Path ladder, String rungs) {
            if (!RUNGS.matcher(rungs).matches()) {
                violation(location, "evidence `" + path + "` has a malformed rung list `" + rungs + "`");
                return;
            }
            if (!Files.isRegularFile(ladder)) {
                violation(location, "evidence `" + path + "` cites rungs but is not a ladder file");
                return;
            }
            Set<String> known = rungsByLadder.computeIfAbsent(ladder, file -> readRungs(file, path));
            for (String rung : rungs.split("[,-]", -1)) {
                if (!known.contains(rung)) {
                    violation(location, "evidence `" + path + "` has no rung `" + rung + "`");
                }
            }
        }

        /** The first column of every data line in a ladder. */
        private Set<String> readRungs(Path ladder, String label) {
            Set<String> rungs = new LinkedHashSet<>();
            readBounded(ladder, label, MAX_LADDER_BYTES).ifPresent(text -> text.lines()
                .filter(line -> !line.isBlank() && !line.startsWith("#"))
                .forEach(line -> {
                    int tab = line.indexOf('\t');
                    rungs.add(tab < 0 ? line : line.substring(0, tab));
                }));
            return rungs;
        }

        /** Lists up to {@code limit} entries of a directory by file name, sorted, reporting an overflow. */
        private List<String> list(Path directory, String label, int limit) {
            List<String> names = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
                for (Path entry : stream) {
                    if (names.size() >= limit) {
                        violation(label, "has more than " + limit + " entries");
                        break;
                    }
                    names.add(entry.getFileName().toString());
                }
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
            names.sort(null);
            return names;
        }

        private void checkCoverage() {
            Path modpacks = root.resolve(MODPACKS_PATH);
            if (!Files.isDirectory(modpacks)) {
                violation(MODPACKS_PATH, "pack directory is missing");
                return;
            }
            for (String pack : list(modpacks, MODPACKS_PATH, MAX_PACKS)) {
                if (!isPack(pack)) {
                    continue;
                }
                for (String pinDirectory : PIN_DIRECTORIES) {
                    Path directory = modpacks.resolve(pack).resolve(pinDirectory);
                    String label = MODPACKS_PATH + "/" + pack + "/" + pinDirectory;
                    if (!Files.isDirectory(directory)) {
                        continue;
                    }
                    for (String file : list(directory, label, MAX_PINS_PER_DIRECTORY)) {
                        if (file.endsWith(PIN_SUFFIX)) {
                            pinnedCount++;
                            checkPinned(label + "/" + file, pack, pinDirectory,
                                file.substring(0, file.length() - PIN_SUFFIX.length()));
                        }
                    }
                }
            }
        }

        private void checkPinned(String location, String pack, String pinDirectory, String name) {
            List<String> matrices = new ArrayList<>();
            List<Row> rows = new ArrayList<>();
            for (Family family : FAMILIES) {
                if (!family.pinDirectories().contains(pinDirectory)) {
                    continue;
                }
                matrices.add(family.file());
                Row row = rowsByFile.get(family.file()).get(name);
                if (row != null) {
                    rows.add(row);
                }
            }
            if (rows.isEmpty()) {
                violation(location, "pinned artifact `" + name + "` has no row in " + String.join(" or ", matrices));
            } else if (rows.stream().noneMatch(row -> row.packs().contains(pack))) {
                violation(location, "no row for `" + name + "` lists pack `" + pack + "` ("
                    + String.join(", ", rows.stream().map(Row::location).toList()) + ")");
            }
        }
    }
}
