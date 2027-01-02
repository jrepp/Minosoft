/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.registries.blocks.properties

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum

/** Vanilla stair shapes (`minecraft:stairs` `shape` property). Separate from
 *  rail [Shapes] — both serialize under the wire key `shape`. */
enum class StairShapes {
    STRAIGHT,
    INNER_LEFT,
    INNER_RIGHT,
    OUTER_LEFT,
    OUTER_RIGHT,
    ;

    companion object : ValuesEnum<StairShapes> {
        override val VALUES = values()
        override val NAME_MAP: Map<String, StairShapes> = EnumUtil.getEnumValues(VALUES)
    }
}
