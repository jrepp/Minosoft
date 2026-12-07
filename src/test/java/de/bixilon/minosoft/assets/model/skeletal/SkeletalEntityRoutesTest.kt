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
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.assets.model.skeletal

import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityModelRegistry
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SkeletalEntityRoutesTest {
    @Test
    fun `adapter registration owns its route and stale close cannot remove a replacement`() {
        val entity = ResourceLocation("test", "skeletal_route_lifecycle")
        val first = SkeletalContentIdentity(ResourceLocation("test", "first"), SkeletalContentFormat.GECKOLIB, "geometry.first")
        val second = SkeletalContentIdentity(ResourceLocation("test", "second"), SkeletalContentFormat.GECKOLIB, "geometry.second")
        val old = GeckoLibEntityModelRegistry.register("first-owner", entity, first)
        try {
            assertEquals(first, SkeletalEntityRoutes.identity(entity))
            assertFailsWith<IllegalArgumentException> { SkeletalEntityRoutes.register(entity, second) }
        } finally {
            old.close()
        }
        assertNull(SkeletalEntityRoutes.identity(entity))
        GeckoLibEntityModelRegistry.register("second-owner", entity, second).use {
            old.close()
            assertEquals(second, SkeletalEntityRoutes.identity(entity))
        }
        assertNull(SkeletalEntityRoutes.identity(entity))
    }

    @Test
    fun `adapter registration fails atomically when another format owns route`() {
        val entity = ResourceLocation("test", "skeletal_route_conflict")
        val native = SkeletalContentIdentity(ResourceLocation("test", "native"), SkeletalContentFormat.MINOSOFT, "native")
        val adapted = SkeletalContentIdentity(ResourceLocation("test", "adapted"), SkeletalContentFormat.GECKOLIB, "geometry.adapted")
        SkeletalEntityRoutes.register(entity, native).use {
            assertFailsWith<IllegalArgumentException> { GeckoLibEntityModelRegistry.register("adapter", entity, adapted) }
            assertEquals(native, SkeletalEntityRoutes.identity(entity))
            assertNull(GeckoLibEntityModelRegistry.identity(entity))
        }
        GeckoLibEntityModelRegistry.register("adapter", entity, adapted).use {
            assertEquals(adapted, SkeletalEntityRoutes.identity(entity))
        }
        assertNull(SkeletalEntityRoutes.identity(entity))
    }
}
