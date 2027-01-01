/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.energy

import de.bixilon.minosoft.modding.loader.fabric.FabricEnergyStorage
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class EnergyStorageTest {
    @Test
    fun `native and Fabric consumers use the same storage contract`() {
        val storages: List<EnergyStorage> = listOf(
            BoundedEnergyStorage(100L, 20L), FabricEnergyStorage(100L, 20L).hostStorage,
        )
        for (storage in storages) {
            assertEquals(80L, storage.insert(200L, simulate = true))
            assertEquals(20L, storage.amount)
            assertEquals(80L, storage.insert(200L))
            assertEquals(100L, storage.capacity)
            assertEquals(100L, storage.extract(200L, simulate = true))
            assertEquals(100L, storage.amount)
            assertEquals(100L, storage.extract(200L))
            assertEquals(0L, storage.amount)
            assertFailsWith<IllegalArgumentException> { storage.insert(-1L) }
            assertFailsWith<IllegalArgumentException> { storage.extract(-1L) }
        }
    }

    @Test
    fun `invalid construction is rejected`() {
        assertFailsWith<IllegalArgumentException> { BoundedEnergyStorage(-1L) }
        assertFailsWith<IllegalArgumentException> { BoundedEnergyStorage(1L, -1L) }
        assertFailsWith<IllegalArgumentException> { BoundedEnergyStorage(1L, 2L) }
    }

    @Test
    fun `zero capacity and maximum long do not overflow`() {
        val empty = BoundedEnergyStorage(0L)
        assertEquals(0L, empty.insert(Long.MAX_VALUE))
        assertEquals(0L, empty.extract(Long.MAX_VALUE))
        val storage = BoundedEnergyStorage(Long.MAX_VALUE, Long.MAX_VALUE - 1L)
        assertEquals(1L, storage.insert(Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, storage.amount)
        assertEquals(0L, storage.insert(Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, storage.extract(Long.MAX_VALUE))
        assertEquals(0L, storage.amount)
    }

    @Test
    fun `concurrent operations account for exactly the committed amount`() {
        val storage = BoundedEnergyStorage(1_000L)
        Executors.newFixedThreadPool(4).use { executor ->
            val inserted = executor.invokeAll(List(64) { Callable { storage.insert(37L) } }).sumOf { it.get() }
            assertEquals(1_000L, inserted)
            assertEquals(inserted, storage.amount)
            val extracted = executor.invokeAll(List(64) { Callable { storage.extract(23L) } }).sumOf { it.get() }
            assertEquals(inserted, extracted)
            assertEquals(0L, storage.amount)
        }
    }
}
