/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.characters;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class CharacterCatalogTest {
    private static String catalog(String matrix) {
        return """
            {"schema":1,"id":"wizard","sourceSha256":"%s","tickRate":20,
             "parts":[{"name":"hat","customModelData":730000,"material":"emissive"}],
             "clips":{"idle":{"frames":[[[%s]]]}}}
            """.formatted("a".repeat(64), matrix);
    }
    private static final String MATRIX = "1,0,0,2,0,1,0,3,0,0,1,4,0,0,0,1";

    @Test void readsRowMajorAffineFramesAndMaterial() {
        var character = CharacterCatalog.parse(catalog(MATRIX));
        assertEquals("emissive",character.parts().getFirst().material());
        assertEquals(2,character.clips().get("idle")[0][0][3]);
        assertThrows(UnsupportedOperationException.class,() -> character.parts().clear());
    }
    @Test void rejectsNonFinitePerspectiveAndMalformedFrames() {
        for (String bad : new String[]{MATRIX.replace("2","1e1000"), MATRIX.replace("2","5000"), "1,0", MATRIX.substring(0,MATRIX.length()-1)+"2"}) {
            assertThrows(IllegalArgumentException.class,() -> CharacterCatalog.parse(catalog(bad)));
        }
        assertThrows(IllegalArgumentException.class,() -> CharacterCatalog.parse(catalog(MATRIX).replace("emissive","unknown")));
        assertThrows(IllegalArgumentException.class,() -> CharacterCatalog.parse(catalog(MATRIX).replace("730000","730000.5")));
    }
    @Test void rejectsNestingBeforeJsonAllocation() {
        assertThrows(IllegalArgumentException.class,() -> CharacterCatalog.parse("[".repeat(17)+"0"+"]".repeat(17)));
    }
    @Test void readsBoundedFile(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("wizard.json");
        Files.writeString(file,catalog(MATRIX));
        assertEquals("wizard",CharacterCatalog.read(file).id());
    }

    @Test void precomputedTransformsPreserveRowMajorTranslation() {
        var frames = CharacterTestMod.prepareFrames(CharacterCatalog.parse(catalog(MATRIX)));
        var point = frames.get("idle")[0][0].getMatrix().transformPosition(new org.joml.Vector3f(1, 2, 3));
        assertEquals(new org.joml.Vector3f(3, 5, 7), point);
    }

    @Test void actualProducerWizardPassesConsumerValidation() throws Exception {
        String directory = System.getenv("MINOSOFT_CHARACTER_CATALOG");
        assumeTrue(directory != null, "Set MINOSOFT_CHARACTER_CATALOG to a content-forge server export");
        var wizard = CharacterCatalog.read(Path.of(directory).resolve("wizard.json"));
        assertEquals(40, wizard.parts().size());
        assertEquals(java.util.Set.of("idle", "walk", "look_at", "fidget", "work_table"), wizard.clips().keySet());
        assertEquals(60, wizard.clips().get("idle").length);
        var transformed = CharacterTestMod.prepareFrames(wizard);
        for (var clip : transformed.values()) for (var frame : clip) for (var part : frame) {
            assertTrue(part.getMatrix().isFinite());
            assertTrue(part.getTranslation().isFinite());
            assertTrue(part.getScale().isFinite());
            assertTrue(part.getLeftRotation().isFinite());
            assertTrue(part.getRightRotation().isFinite());
        }
    }
}
