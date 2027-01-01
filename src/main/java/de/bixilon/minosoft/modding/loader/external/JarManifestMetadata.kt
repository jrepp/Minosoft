/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.external

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Read only the main attributes; per-entry signature sections do not supply mod version metadata. */
internal object JarManifestMetadata {
    fun mainSection(input: InputStream, limit: Int): ByteArray {
        require(limit in 0..ExternalModDiscovery.MAX_METADATA_BYTES)
        val output = ByteArrayOutputStream(minOf(limit, 4096))
        var lineBytes = 0
        var last = -1
        while (true) {
            val next = input.read()
            if (next < 0) return output.toByteArray()
            require(output.size() < limit) { "JAR manifest main section exceeds $limit bytes." }
            output.write(next)
            if (next == 10) {
                if (lineBytes == 0 || lineBytes == 1 && last == 13) return output.toByteArray()
                lineBytes = 0
            } else lineBytes++
            last = next
        }
    }
}
