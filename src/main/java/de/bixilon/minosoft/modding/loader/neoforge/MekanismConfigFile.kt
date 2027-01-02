/*
 * Minosoft
 * Copyright (C) 2027 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.dataformat.toml.TomlFactory
import com.fasterxml.jackson.dataformat.toml.TomlMapper
import java.math.BigInteger

/**
 * A config file that the server sent. In 10.5 everything is in one outer section and energies are text with a fraction.
 * 10.7 has no such section and whole numbers ([whole]).
 */
internal class MekanismConfigFile private constructor(private val root: JsonNode, val whole: Boolean) {

    /** Null if it is not in the file */
    operator fun get(vararg path: String): JsonNode? = path.fold(root) { node, name -> node.path(name) }.takeUnless { it.isMissingNode }

    /** In 1/10000 J */
    fun energy(node: JsonNode?): BigInteger {
        require(node != null && if (whole) node.isIntegralNumber else node.isTextual && ENERGY.matches(node.textValue())) { "Invalid synchronized energy: $node" }
        val energy = if (whole) node.bigIntegerValue() * QUANTA else node.textValue().toBigDecimal().movePointRight(4).toBigIntegerExact()
        require(energy.signum() >= 0 && energy <= MAX_ENERGY) { "Synchronized energy is out of range: $node" }
        return energy
    }

    companion object {
        val QUANTA: BigInteger = BigInteger.valueOf(10_000L)
        val MAX_ENERGY = BigInteger("184467440737095516159999")
        private const val MAX_BYTES = 65_536
        private val ENERGY = Regex("[0-9]{1,20}(\\.[0-9]{1,4})?")
        private val MAPPER = TomlMapper(TomlFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build()).build())

        /** [section] is the outer one of 10.5 */
        fun read(bytes: ByteArray, section: String): MekanismConfigFile {
            require(bytes.size <= MAX_BYTES) { "Synchronized config exceeds 64 KiB." }
            val root = MAPPER.readTree(bytes)
            require(root != null && root.isObject) { "Invalid synchronized config." }
            val outer = root.path(section)
            return if (outer.isMissingNode) MekanismConfigFile(root, true) else MekanismConfigFile(outer, false)
        }
    }
}
