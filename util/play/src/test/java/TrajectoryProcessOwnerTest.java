/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrajectoryProcessOwnerTest {
    @Test void onlyTheExplicitSelectedTrajectoryConflicts() {
        assertTrue(TrajectoryProcessOwner.mayOwn(new String[]{"--mod-trajectory=main"}, "main"));
        assertTrue(TrajectoryProcessOwner.mayOwn(new String[]{"--mod-trajectory", "main"}, "main"));
        assertFalse(TrajectoryProcessOwner.mayOwn(new String[]{"--mod-trajectory=main-copy"}, "main"));
        assertFalse(TrajectoryProcessOwner.mayOwn(new String[]{"--mod-trajectory=main"}, "isolated"));
    }

    @Test void UnknownOrAmbiguousIdentityRemainsAConflict() {
        assertTrue(TrajectoryProcessOwner.mayOwn(null, "main"));
        assertTrue(TrajectoryProcessOwner.mayOwn(new String[]{}, "main"));
        assertTrue(TrajectoryProcessOwner.mayOwn(new String[]{"--mod-trajectory="}, "main"));
        assertTrue(TrajectoryProcessOwner.mayOwn(new String[]{"--mod-trajectory"}, "main"));
        assertTrue(TrajectoryProcessOwner.mayOwn(new String[]{"--mod-trajectory=other", "--mod-trajectory=main"}, "isolated"));
        assertTrue(TrajectoryProcessOwner.mayOwn(new String[]{"--mod-trajectory=../other"}, "isolated"));
    }
}
