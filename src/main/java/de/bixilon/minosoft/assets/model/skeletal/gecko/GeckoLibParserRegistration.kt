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

package de.bixilon.minosoft.assets.model.skeletal.gecko

import de.bixilon.minosoft.assets.model.skeletal.*
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationRuntimeFactory
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationBackend
import java.io.InputStream

object GeckoGeometryParser : SkeletalGeometryParser {
    override val format = SkeletalContentFormat.GECKOLIB
    override val suffixes = setOf(".geo.json")

    override fun parse(context: SkeletalParseContext, input: InputStream) = GeckoLibParser().parseGeometry(context.source, input)
}

object GeckoAnimationParser : SkeletalAnimationParser {
    override val format = SkeletalContentFormat.GECKOLIB
    override val suffixes = setOf(".animation.json", ".rp_anim.json")

    override fun parse(context: SkeletalParseContext, input: InputStream) = GeckoLibParser().parseAnimations(context.source, input)
}

val GECKO_PARSER_REGISTRATION = SkeletalParserRegistration(
    id = "minosoft:geckolib-json",
    geometry = GeckoGeometryParser,
    animation = GeckoAnimationParser,
    animationRuntimeFactory = SkeletalAnimationRuntimeFactory(::GeckoLibAnimationBackend),
)
