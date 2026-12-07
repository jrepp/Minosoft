/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import org.testng.Assert.assertEquals
import org.testng.annotations.Test

class GeckoCandidateSparseFrameTest {
    @Test
    fun sparseFrameClassificationRejectsUnexpectedEmptyGeometry() {
        assertEquals(classifySparseCandidateFrame(0, true, 0.0, true), SparseCandidateFrame.COLLAPSED)
        assertEquals(classifySparseCandidateFrame(0, false, .0001, true), SparseCandidateFrame.SMALL)
        assertEquals(classifySparseCandidateFrame(3, false, 35.0, true), SparseCandidateFrame.SMALL)
        assertEquals(classifySparseCandidateFrame(0, false, 35.0, true), SparseCandidateFrame.INVALID)
        assertEquals(classifySparseCandidateFrame(3, false, 81.0, true), SparseCandidateFrame.INVALID)
        assertEquals(classifySparseCandidateFrame(3, false, 2.0, false), SparseCandidateFrame.INVALID)
        assertEquals(classifySparseCandidateFrame(0, false, Double.NaN, true), SparseCandidateFrame.INVALID)
    }
}
