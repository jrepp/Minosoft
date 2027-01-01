/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.modding.loader.external.ExternalModAssetsManager
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** Exact framework resource dependency, namespace-filtered before shared locale projection. */
object NeoForgeLoaderAssets {
    const val FILENAME="neoforge-20.4.253-universal.jar"
    const val SHA256="fb939de1e6aa86bba29255a8734380a993e66986bd76aa38a723c0275cb1b975"
    private const val MAX_BYTES=32*1024*1024
    fun resolve(root: Path, declared: String?): Path? {
        val directory=root.resolve("loader")
        if(declared==null) {
            require(!Files.exists(directory)) { "Undeclared NeoForge loader asset directory." }
            return null
        }
        require(declared==SHA256) { "Unsupported NeoForge loader asset artifact." }
        require(Files.isDirectory(directory) && !Files.isSymbolicLink(directory))
        val files=Files.list(directory).use { it.limit(2).toList() }
        val path=directory.resolve(FILENAME)
        require(files==listOf(path) && Files.isRegularFile(path) && !Files.isSymbolicLink(path) && Files.size(path)<=MAX_BYTES)
        val digest=MessageDigest.getInstance("SHA-256");var total=0
        Files.newInputStream(path).use { input ->
            val buffer=ByteArray(8192)
            while(true) {
                val count=input.read(buffer);if(count<0) break
                total+=count;require(total<=MAX_BYTES);digest.update(buffer,0,count)
            }
        }
        require(digest.digest().joinToString("") { "%02x".format(it) }==SHA256) { "NeoForge loader asset hash mismatch." }
        return path
    }
    fun manager(path: Path)=ExternalModAssetsManager(path,entryFilter={ it.startsWith("assets/neoforge/") })
}
