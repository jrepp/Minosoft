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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.bixilon.minosoft.guardrails.ComplianceMatrices.Family;
import de.bixilon.minosoft.guardrails.ComplianceMatrices.Outcome;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ComplianceMatricesTest {
    private static final Family CLIENT = ComplianceMatrices.FAMILIES.get(0);
    private static final Family CONTENT = ComplianceMatrices.FAMILIES.get(1);
    private static final Family SHADERS = ComplianceMatrices.FAMILIES.get(2);
    private static final Family SERVER = ComplianceMatrices.FAMILIES.get(3);
    private static final String LADDER_EVIDENCE = "alpha/ladder.tsv:10";

    @TempDir
    Path root;

    /** A conforming repository: one pack pinning a mod, a resource pack and a shader pack, each with a row. */
    @BeforeEach
    void conformingRepository() throws IOException {
        write("modpacks/alpha/pack.toml", "name = \"alpha\"\n");
        write("modpacks/alpha/ladder.tsv", "# rung\tarea\n00\tpack\n10\tadapter\n20\trender\n");
        write("modpacks/alpha/mods/widget.pw.toml", "");
        write("modpacks/alpha/resourcepacks/skin.pw.toml", "");
        write("modpacks/alpha/shaderpacks/glow.pw.toml", "");
        write("doc/evidence.md", "evidence\n");
        write("tools/bridge/build.gradle.kts", "");
        matrix(CLIENT, row(CLIENT, "widget", "alpha", "required", "ready", LADDER_EVIDENCE));
        matrix(CONTENT, row(CONTENT, "skin", "alpha", "optional", "n/a", "alpha/ladder.tsv:00-20; doc/evidence.md"));
        matrix(SHADERS, row(SHADERS, "glow", "alpha;(external override)", "candidate", "partial", "alpha/shaderpacks"));
        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "none", "doc/evidence.md"));
    }

    private void write(String path, String text) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private static String row(Family family, String name, String packs, String capstone, String status, String evidence) {
        List<String> fields = new ArrayList<>(List.of(name, "1.0", packs, capstone));
        fields.addAll(Collections.nCopies(family.surfaces().size(), status));
        fields.addAll(List.of("None recorded", evidence));
        return String.join("\t", fields);
    }

    private void matrix(Family family, String... rows) throws IOException {
        write("modpacks/compliance/" + family.file(),
            "# Copyright\n\n" + String.join("\t", family.header()) + "\n" + String.join("\n", rows) + "\n");
    }

    private List<String> violations() {
        return ComplianceMatrices.validate(root).violations();
    }

    private void assertSingleViolation(String location, String message) {
        List<String> violations = violations();
        assertEquals(1, violations.size(), violations.toString());
        assertTrue(violations.getFirst().startsWith(location + "  "), violations.getFirst());
        assertTrue(violations.getFirst().contains(message), violations.getFirst());
    }

    @Test
    void conformingMatricesPassAndAreCounted() {
        Outcome outcome = ComplianceMatrices.validate(root);

        assertTrue(outcome.passed(), outcome.violations().toString());
        assertEquals(4, outcome.rows());
        assertEquals(3, outcome.pinned());
    }

    @Test
    void headerMustMatchTheFamily() throws IOException {
        write("modpacks/compliance/client-mods.tsv",
            String.join("\t", SERVER.header()) + "\n" + row(CLIENT, "widget", "alpha", "required", "ready", LADDER_EVIDENCE) + "\n");

        List<String> violations = violations();
        assertTrue(violations.getFirst().startsWith("modpacks/compliance/client-mods.tsv:1  unexpected header"), violations.toString());
    }

    @Test
    void missingMatrixAndMissingHeaderAreRejected() throws IOException {
        Files.delete(root.resolve("modpacks/compliance/server.tsv"));
        assertSingleViolation("modpacks/compliance/server.tsv", "matrix file is missing");

        write("modpacks/compliance/server.tsv", "# only a comment\n");
        assertSingleViolation("modpacks/compliance/server.tsv", "has no header line");
    }

    @Test
    void rowsNeedExactlyTheHeaderFieldCount() throws IOException {
        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "none", "doc/evidence.md") + "\textra");

        assertSingleViolation("modpacks/compliance/server.tsv:4", "expected 14 tab-separated fields, found 15");
    }

    @Test
    void emptyAndPaddedFieldsAreRejected() throws IOException {
        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "none", ""));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "`evidence` is empty");

        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", " none", "doc/evidence.md"));
        assertTrue(violations().getFirst().contains("`installs` is empty, padded"));
    }

    @Test
    void duplicateNamesAreRejectedWithBothLines() throws IOException {
        String row = row(SERVER, "bridge", "tools/bridge", "deferred", "none", "doc/evidence.md");
        matrix(SERVER, row, row);

        assertSingleViolation("modpacks/compliance/server.tsv:5",
            "duplicate name `bridge` (first at modpacks/compliance/server.tsv:4)");
    }

    @Test
    void statusAndCapstoneUseTheirVocabularies() throws IOException {
        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "done", "doc/evidence.md"));
        List<String> statuses = violations();
        assertEquals(SERVER.surfaces().size(), statuses.size(), statuses.toString());
        assertTrue(statuses.getFirst().contains("`installs` is `done`"), statuses.getFirst());

        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "ready", "none", "doc/evidence.md"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "capstone `ready` is not one of");
    }

    @Test
    void packsEntriesMustBePacksPathsOrNotes() throws IOException {
        matrix(SERVER, row(SERVER, "bridge", "beta", "deferred", "none", "doc/evidence.md"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "packs entry `beta` is neither a pack");

        matrix(SERVER, row(SERVER, "bridge", "all but alpha", "deferred", "none", "doc/evidence.md"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "packs entry `all but alpha` is not a pack name");

        matrix(SERVER, row(SERVER, "bridge", "../outside", "deferred", "none", "doc/evidence.md"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "packs entry `../outside` is not a pack name");

        matrix(SERVER, row(SERVER, "bridge", "alpha;;alpha", "deferred", "none", "doc/evidence.md"));
        List<String> violations = violations();
        assertTrue(violations.get(0).contains("`packs` has an empty entry"), violations.toString());
        assertTrue(violations.get(1).contains("packs entry `alpha` is listed twice"), violations.toString());
    }

    @Test
    void directoriesWithoutPackMetadataAreNotPacks() throws IOException {
        matrix(SERVER, row(SERVER, "bridge", "compliance", "deferred", "none", "doc/evidence.md"));

        assertSingleViolation("modpacks/compliance/server.tsv:4", "packs entry `compliance` is neither a pack");
    }

    @Test
    void evidenceMustResolveToAnExistingPath() throws IOException {
        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "none", "doc/missing.md"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "evidence `doc/missing.md` exists neither");

        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "none", "/etc/hosts"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "evidence `/etc/hosts` is not a relative path");
    }

    @Test
    void citedRungsMustExistInTheLadder() throws IOException {
        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "none", "alpha/ladder.tsv:10,30"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "evidence `alpha/ladder.tsv` has no rung `30`");

        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "none", "alpha/ladder.tsv:ten"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "malformed rung list `ten`");

        matrix(SERVER, row(SERVER, "bridge", "tools/bridge", "deferred", "none", "alpha/mods:10"));
        assertSingleViolation("modpacks/compliance/server.tsv:4", "cites rungs but is not a ladder file");
    }

    @Test
    void everyPinnedArtifactNeedsARowInItsFamily() throws IOException {
        write("modpacks/alpha/mods/extra.pw.toml", "");
        assertSingleViolation("modpacks/alpha/mods/extra.pw.toml",
            "pinned artifact `extra` has no row in client-mods.tsv or content.tsv or server.tsv");
        Files.delete(root.resolve("modpacks/alpha/mods/extra.pw.toml"));

        // A shader pack is judged by the shader matrix, so a content row does not cover it.
        matrix(SHADERS);
        matrix(CONTENT, row(CONTENT, "skin", "alpha", "optional", "n/a", "doc/evidence.md"),
            row(CONTENT, "glow", "alpha", "optional", "none", "doc/evidence.md"));
        assertSingleViolation("modpacks/alpha/shaderpacks/glow.pw.toml", "pinned artifact `glow` has no row in shader-packs.tsv");
    }

    @Test
    void aRowMustListEveryPackThatPinsItsArtifact() throws IOException {
        write("modpacks/beta/pack.toml", "name = \"beta\"\n");
        write("modpacks/beta/mods/widget.pw.toml", "");

        assertSingleViolation("modpacks/beta/mods/widget.pw.toml",
            "no row for `widget` lists pack `beta` (modpacks/compliance/client-mods.tsv:4)");
    }

    @Test
    void oversizedAndUndecodableInputIsRejected() throws IOException {
        write("modpacks/compliance/server.tsv", "#" + "x".repeat(ComplianceMatrices.MAX_MATRIX_BYTES) + "\n");
        assertSingleViolation("modpacks/compliance/server.tsv", "exceeds the " + ComplianceMatrices.MAX_MATRIX_BYTES + " byte bound");

        Files.write(root.resolve("modpacks/compliance/server.tsv"), new byte[] {(byte) 0xC3, (byte) 0x28});
        assertSingleViolation("modpacks/compliance/server.tsv", "is not valid UTF-8");
    }

    @Test
    void rowCountIsBounded() throws IOException {
        String[] rows = new String[ComplianceMatrices.MAX_ROWS + 1];
        for (int index = 0; index < rows.length; index++) {
            rows[index] = row(SERVER, "bridge-" + index, "tools/bridge", "deferred", "none", "doc/evidence.md");
        }
        matrix(SERVER, rows);

        assertSingleViolation("modpacks/compliance/server.tsv:" + (ComplianceMatrices.MAX_ROWS + 4),
            "more than " + ComplianceMatrices.MAX_ROWS + " rows");
    }

    @Test
    void runReportsEveryViolationAndFails() throws IOException {
        ByteArrayOutputStream passing = new ByteArrayOutputStream();
        assertEquals(0, ComplianceMatrices.run(root, new PrintStream(passing, true, StandardCharsets.UTF_8)));
        assertTrue(passing.toString(StandardCharsets.UTF_8).contains("4 compliance matrices conform (4 rows, 3 pinned artifacts"));

        matrix(SERVER, row(SERVER, "bridge", "beta", "ready", "none", "doc/missing.md"));
        ByteArrayOutputStream failing = new ByteArrayOutputStream();
        assertEquals(1, ComplianceMatrices.run(root, new PrintStream(failing, true, StandardCharsets.UTF_8)));
        String report = failing.toString(StandardCharsets.UTF_8);
        assertTrue(report.contains("[data.compliance-matrices]"), report);
        assertTrue(report.contains("server.tsv:4  capstone `ready`"), report);
        assertTrue(report.contains("server.tsv:4  packs entry `beta`"), report);
        assertTrue(report.contains("server.tsv:4  evidence `doc/missing.md`"), report);
    }
}
