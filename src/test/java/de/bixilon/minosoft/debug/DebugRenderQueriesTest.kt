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

package de.bixilon.minosoft.debug

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DebugRenderQueriesTest {
    @Test
    fun `query parser applies bounded defaults and stable section order`() {
        val defaults = DebugRenderQueries.parseQuery(DebugJson.MAPPER.createObjectNode())
        assertEquals(listOf(DebugRenderQueries.Section.SUMMARY), defaults.sections)
        assertEquals(16, defaults.maxRows)

        val selected = DebugRenderQueries.parseQuery(DebugJson.MAPPER.readTree("""
            {"sections":["coverage","summary","graph"],"maxRows":3,"section":{"x":-2,"y":4,"z":9},
             "fields":["/summary/shaderFingerprint","/coverage/section"]}
        """))
        assertEquals(
            listOf(
                DebugRenderQueries.Section.SUMMARY,
                DebugRenderQueries.Section.GRAPH,
                DebugRenderQueries.Section.COVERAGE,
            ),
            selected.sections,
        )
        assertEquals(3, selected.maxRows)
        assertEquals(-2, selected.position?.x)
        assertEquals(listOf("/summary/shaderFingerprint", "/coverage/section"), selected.fields)
    }

    @Test
    fun `query parser rejects unbounded and ambiguous requests`() {
        assertInvalid("""{"maxRows":33}""")
        assertInvalid("""{"sections":["summary","summary"]}""")
        assertInvalid("""{"sections":["raw"]}""")
        assertInvalid("""{"unknown":true}""")
        assertInvalid("""{"fields":["summary/shaderFingerprint"]}""")
        assertInvalid("""{"fields":["/summary/~2invalid"]}""")
    }

    @Test
    fun `field projection preserves object paths and rejects unavailable traversal`() {
        val data = DebugJson.MAPPER.readTree("""
            {"summary":{"shaderFingerprint":"abc","viewDistance":6},"graph":{"passCount":4}}
        """) as com.fasterxml.jackson.databind.node.ObjectNode
        val projected = DebugRenderQueries.projectData(
            data,
            listOf("/summary/shaderFingerprint", "/graph"),
        )
        assertEquals("abc", projected.path("summary").path("shaderFingerprint").asText())
        assertEquals(4, projected.path("graph").path("passCount").asInt())
        assertFalse(projected.path("summary").has("viewDistance"))

        assertThrows(DebugOperationException::class.java) {
            DebugRenderQueries.projectData(data, listOf("/summary/missing"))
        }
        assertThrows(DebugOperationException::class.java) {
            DebugRenderQueries.projectData(data, listOf("/summary/shaderFingerprint/value"))
        }
    }

    @Test
    fun `shader source parser and window never return an unbounded source`() {
        val request = DebugRenderQueries.parseSource(DebugJson.MAPPER.readTree("""
            {"program":"gbuffers_terrain","stage":"fragment","startLine":2,"lineCount":2}
        """))
        assertEquals("gbuffers_terrain", request.program)
        assertEquals("fragment", request.stage)

        val longLine = "x".repeat(240)
        val result = DebugRenderQueries.sourceWindow("first\n$longLine\nthird\nfourth", 2, 2)
        assertEquals(4, result.path("lineCount").asInt())
        assertEquals(2, result.path("returnedLines").asInt())
        assertEquals(64, result.path("sha256").asText().length)
        assertEquals(2, result.path("lines").first().path("number").asInt())
        assertEquals(192, result.path("lines").first().path("text").asText().length)
        assertTrue(result.path("lines").first().path("truncated").asBoolean())
        assertFalse(result.toString().contains(longLine))

        assertInvalid("""{"program":"p","stage":"fragment","lineCount":33}""", source = true)
        assertInvalid("""{"program":"p","stage":"arbitrary","lineCount":1}""", source = true)
    }

    @Test
    fun `native section evidence reports only observed visibility boundaries`() {
        val evidence = DebugRenderQueries::explainNativeVisibility
        assertEquals(DebugRenderQueries.NativeVisibilityEvidence.ABSENT_OR_AWAITING_UPLOAD, evidence(false, false, false, false))
        assertEquals(DebugRenderQueries.NativeVisibilityEvidence.OUTSIDE_DISTANCE, evidence(true, false, false, false))
        assertEquals(DebugRenderQueries.NativeVisibilityEvidence.OUTSIDE_FRUSTUM, evidence(true, true, false, false))
        assertEquals(DebugRenderQueries.NativeVisibilityEvidence.DISCONNECTED_OR_OCCLUDED, evidence(true, true, true, false))
        assertEquals(DebugRenderQueries.NativeVisibilityEvidence.VISIBLE_CANDIDATE, evidence(true, true, true, true))
    }

    @Test
    fun `correlation rejects stale expectations and captures`() {
        val current = DebugRenderQueries.Correlation(
            endpointGeneration = 3,
            frame = 40,
            worldEpoch = 5,
            graphGeneration = 6,
            shaderGeneration = 7,
            terrainGeneration = 8,
        )
        assertNotReady {
            DebugRenderQueries.requireExpected(
                DebugRenderQueries.ExpectedCorrelation(shaderGeneration = 6),
                current,
            )
        }
        assertNotReady { DebugRenderQueries.requireStable(current, current.copy(frame = 41)) }
        DebugRenderQueries.requireExpected(
            DebugRenderQueries.ExpectedCorrelation(frame = 40, terrainGeneration = 8),
            current,
        )
        DebugRenderQueries.requireStable(current, current)
    }

    @Test
    fun `serialized result is rejected above the inline byte bound`() {
        val small = DebugJson.MAPPER.createObjectNode().put("value", "bounded")
        DebugRenderQueries.requireInlineBudget(small)

        val oversized = DebugJson.MAPPER.createObjectNode()
            .put("value", "x".repeat(DebugRenderQueries.MAX_INLINE_BYTES))
        val error = assertThrows(DebugOperationException::class.java) {
            DebugRenderQueries.requireInlineBudget(oversized)
        }
        assertEquals("limit_exceeded", error.code())
    }

    @Test
    fun `render query descriptors are typed bounded and read only`() {
        assertEquals(DebugOperationDescriptor.Effect.READ_ONLY, DebugRenderQueries.QUERY_DESCRIPTOR.effect())
        assertEquals(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER, DebugRenderQueries.QUERY_DESCRIPTOR.ownerThread())
        assertEquals(
            DebugRenderQueries.MAX_ROWS,
            DebugRenderQueries.QUERY_DESCRIPTOR.requestSchema().path("properties").path("maxRows").path("maximum").asInt(),
        )
        assertEquals(
            DebugRenderQueries.MAX_FIELDS,
            DebugRenderQueries.QUERY_DESCRIPTOR.requestSchema().path("properties").path("fields").path("maxItems").asInt(),
        )
        assertEquals(DebugOperationDescriptor.Effect.READ_ONLY, DebugRenderQueries.SHADER_SOURCE_DESCRIPTOR.effect())
        assertEquals(
            DebugRenderQueries.MAX_SOURCE_LINES,
            DebugRenderQueries.SHADER_SOURCE_DESCRIPTOR.requestSchema().path("properties").path("lineCount").path("maximum").asInt(),
        )
    }

    private fun assertInvalid(json: String, source: Boolean = false) {
        val error = assertThrows(DebugOperationException::class.java) {
            val body = DebugJson.MAPPER.readTree(json)
            if (source) DebugRenderQueries.parseSource(body) else DebugRenderQueries.parseQuery(body)
        }
        assertEquals("invalid_request", error.code())
    }

    private fun assertNotReady(block: () -> Unit) {
        val error = assertThrows(DebugOperationException::class.java, block)
        assertEquals("not_ready", error.code())
    }
}
