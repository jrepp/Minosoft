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

package de.bixilon.minosoft.gui.rendering.font.renderer.component

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.text.BaseComponent
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.gui.rendering.font.manager.FontManager
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextOffset
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderInfo
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.font.types.FontType
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import org.testng.Assert.assertEquals
import org.testng.annotations.DataProvider
import org.testng.annotations.Test

@Test(groups = ["font"])
class WordWrapTest {
    /** Every character is 5 wide, with 1 between them. */
    private class Font(consumer: DummyComponentConsumer) : FontType {
        private val character = consumer.ConsumerCodePointRenderer(width = 5.0f)
        override fun get(codePoint: Int) = character
    }

    private fun lines(text: ChatComponent, width: Float, properties: TextRenderProperties = TextRenderProperties(shadow = false), height: Float = Float.MAX_VALUE): List<String> {
        val consumer = DummyComponentConsumer()
        val manager = FontManager(Font(consumer))
        val info = TextRenderInfo(Vec2f(width, height))
        ChatComponentRenderer.render(TextOffset(Vec2f(10, 10)), manager, properties, info, null, null, text)
        val measured = info.lineIndex
        info.rewind()
        ChatComponentRenderer.render(TextOffset(Vec2f(10, 10)), manager, properties, info, consumer, null, text)
        assertEquals(info.lineIndex, measured, "It must be drawn in the same lines as it was measured")
        return info.lines.map { it.text.message }
    }

    @DataProvider
    fun texts(): Array<Array<Any>> = arrayOf(
        arrayOf("aaa bbb", 41.0f, listOf("aaa bbb")),
        arrayOf("aaa bbb", 40.0f, listOf("aaa ", "bbb")),
        arrayOf("aaa bbb", 17.0f, listOf("aaa", "bbb")), // not even the space fits
        arrayOf("aaa b", 17.0f, listOf("aaa", "b")),
        arrayOf("a bbbbbb", 17.0f, listOf("a b", "bbb", "bb")), // never fits, so there is no point in moving it
        arrayOf("aa bb cc dd", 29.0f, listOf("aa bb", "cc dd")),
        arrayOf("aaa bbb\nccc", 40.0f, listOf("aaa ", "bbb", "ccc")),
    )

    @Test(dataProvider = "texts")
    fun `breaks between words`(text: String, width: Float, expected: List<String>) {
        for (alignment in HorizontalAlignments.entries) {
            assertEquals(lines(TextComponent(text), width, TextRenderProperties(alignment = alignment, shadow = false)), expected)
        }
    }

    fun `words of different parts`() {
        assertEquals(lines(BaseComponent(TextComponent("aaa "), TextComponent("bbb")), 40.0f), listOf("aaa ", "bbb"))
    }

    fun `off for typed text`() {
        assertEquals(lines(TextComponent("aaa bbb"), 29.0f, TextRenderProperties(shadow = false, wrapWords = false)), listOf("aaa b", "bb"))
    }

    fun `cut instead of wrapped in a single line`() {
        assertEquals(lines(TextComponent("aaa bbb"), 29.0f, height = 11.0f).first(), "aaa b")
    }
}
