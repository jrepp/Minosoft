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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.bixilon.minosoft.guardrails.Guardrails.Outcome;
import de.bixilon.minosoft.guardrails.Guardrails.SourceFile;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GuardrailsTest {
    private static final String LICENSE = "/* GNU General Public License */\n";
    private static final String DATA_PATH = "src/main/java/de/bixilon/minosoft/data/world/Thing.kt";

    private static SourceFile source(String path, String body) {
        return Guardrails.parse(path, LICENSE + body);
    }

    private static Outcome evaluate(Map<String, Integer> baseline, SourceFile... files) {
        return Guardrails.evaluate(Guardrails.rules(), List.of(files), baseline);
    }

    @Test
    void conformingSourcePasses() {
        Outcome outcome = evaluate(Map.of(), source(DATA_PATH, "package de.bixilon.minosoft.data.world\nclass Thing\n"));

        assertTrue(outcome.passed(), outcome.violations().toString());
        assertTrue(outcome.stale().isEmpty());
    }

    @Test
    void simulationImportingPresentationIsRejectedWithItsLine() {
        Outcome outcome = evaluate(Map.of(), source(DATA_PATH,
            "package de.bixilon.minosoft.data.world\nimport de.bixilon.minosoft.gui.rendering.RenderContext\n"));

        assertFalse(outcome.passed());
        String violation = outcome.violations().getFirst();
        assertTrue(violation.startsWith("[layer.simulation-below-presentation]"), violation);
        assertTrue(violation.contains(DATA_PATH + ":3"), violation);
    }

    @Test
    void acceptedDebtIsToleratedButMayNotGrow() {
        String one = "package de.bixilon.minosoft.data.world\nimport de.bixilon.minosoft.gui.A\n";
        Map<String, Integer> baseline = Map.of("layer.simulation-below-presentation\t" + DATA_PATH, 1);

        assertTrue(evaluate(baseline, source(DATA_PATH, one)).passed());
        assertFalse(evaluate(baseline, source(DATA_PATH, one + "import de.bixilon.minosoft.gui.B\n")).passed());
    }

    @Test
    void improvedDebtIsReportedStaleAndTightened() {
        Map<String, Integer> baseline = Map.of(
            "layer.simulation-below-presentation\t" + DATA_PATH, 2,
            "hygiene.console-output\tsrc/main/java/de/bixilon/minosoft/Removed.kt", 4);
        Outcome outcome = evaluate(baseline, source(DATA_PATH,
            "package de.bixilon.minosoft.data.world\nimport de.bixilon.minosoft.gui.A\n"));

        assertTrue(outcome.passed());
        assertEquals(2, outcome.stale().size());
        assertEquals(Map.of("layer.simulation-below-presentation\t" + DATA_PATH, 1), outcome.tightened());
    }

    @Test
    void graphicsApiIsContainedToTheBackend() {
        String body = "import org.lwjgl.opengl.GL11.glClear\n";
        SourceFile backend = source("src/main/java/de/bixilon/minosoft/gui/rendering/system/opengl/Device.kt",
            "package de.bixilon.minosoft.gui.rendering.system.opengl\n" + body);
        SourceFile renderer = source("src/main/java/de/bixilon/minosoft/gui/rendering/sky/Sky.kt",
            "package de.bixilon.minosoft.gui.rendering.sky\n" + body);

        assertTrue(evaluate(Map.of(), backend).passed());
        assertTrue(evaluate(Map.of(), renderer).violations().getFirst().startsWith("[backend.graphics-api-containment]"));
    }

    @Test
    void brandNamesAreRejectedOnlyOutsideAdapterPackages() {
        String body = "val pack = \"bliss\"\n";
        SourceFile adapter = source("src/main/java/de/bixilon/minosoft/modding/loader/fabric/Adapter.kt",
            "package de.bixilon.minosoft.modding.loader.fabric\n" + body);
        SourceFile engine = source("src/main/java/de/bixilon/minosoft/gui/rendering/sky/Sky.kt",
            "package de.bixilon.minosoft.gui.rendering.sky\n// bliss is only mentioned in a comment here\n");
        SourceFile branded = source("src/main/java/de/bixilon/minosoft/gui/rendering/sky/Sky.kt",
            "package de.bixilon.minosoft.gui.rendering.sky\n" + body);

        assertTrue(evaluate(Map.of(), adapter, engine).passed());
        assertTrue(evaluate(Map.of(), branded).violations().getFirst().startsWith("[compat.neutral-engine-naming]"));
    }

    @Test
    void loaderSpecificImportsAndMachineBrandsStayAtTheEdge() {
        for (String loader : List.of("fabric", "neoforge")) {
            String body = "import de.bixilon.minosoft.modding.loader." + loader + ".Adapter\n";
            Outcome engine = evaluate(Map.of(), source(DATA_PATH, "package de.bixilon.minosoft.data.world\n" + body));
            assertFalse(engine.passed());
            assertTrue(engine.violations().stream().anyMatch(value -> value.startsWith("[layer.mod-adapters-at-the-edge]")));
            assertTrue(evaluate(Map.of(), source("src/main/java/de/bixilon/minosoft/modding/loader/" + loader + "/Adapter.kt",
                "package de.bixilon.minosoft.modding.loader." + loader + "\n" + body)).passed());
        }
        Outcome branded = evaluate(Map.of(), source(DATA_PATH, "package de.bixilon.minosoft.data.world\nval machine = \"mekanism:energized_smelter\"\n"));
        assertTrue(branded.violations().stream().anyMatch(value -> value.startsWith("[compat.neutral-engine-naming]")));
    }

    @Test
    void oversizedFilesAndMissingLicensesAreRejected() {
        SourceFile large = source(DATA_PATH, "package de.bixilon.minosoft.data.world\n" + "val x = 1\n".repeat(800));
        SourceFile unlicensed = Guardrails.parse(DATA_PATH, "package de.bixilon.minosoft.data.world\n");

        assertTrue(evaluate(Map.of(), large).violations().getFirst().startsWith("[size.main-source-file]"));
        assertTrue(evaluate(Map.of(), unlicensed).violations().getFirst().startsWith("[license.header]"));
    }

    @Test
    void baselineRoundTripsAndRejectsMalformedInput() {
        Map<String, Integer> baseline = Map.of("size.main-source-file\tutil/play/Play.java", 5947);

        assertEquals(baseline, Guardrails.parseBaseline(Guardrails.formatBaseline(baseline)));
        assertThrows(IllegalArgumentException.class, () -> Guardrails.parseBaseline(List.of("rule\tpath")));
        assertThrows(IllegalArgumentException.class, () -> Guardrails.parseBaseline(List.of("r\tp\t1", "r\tp\t2")));
        assertThrows(IllegalArgumentException.class, () -> Guardrails.parseBaseline(List.of("r\tp\t-1")));
    }
}
