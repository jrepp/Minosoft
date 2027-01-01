/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.energy

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.fabric.FabricEnergyStorage
import java.math.BigInteger
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class AtomicEnergyStorageTest {
    private val unit = EnergyUnits.jouleQuanta(4)
    private fun n(value: Long) = value.toBigInteger()
    @Test fun `pair transfer commits exactly once and simulation returns an unchanged coherent pair`() {
        val source=AtomicEnergyStorage(unit,n(100),n(80)); val target=AtomicEnergyStorage(unit,n(10))
        val before=source.snapshotWith(target)
        val simulation=source.transferTo(target,n(50),true)
        assertEquals(n(10),simulation.amount); assertEquals(BigInteger.ZERO,simulation.committedAmount)
        assertEquals(before,simulation.before); assertEquals(before,simulation.after)
        val moved=source.transferTo(target,n(50))
        assertEquals(n(10),moved.committedAmount); assertEquals(n(70),moved.after.source.amount); assertEquals(n(10),moved.after.destination.amount)
        assertEquals(1L,moved.after.source.revision); assertEquals(1L,moved.after.destination.revision)
        assertEquals(moved.after,source.snapshotWith(target))
        assertEquals(BigInteger.ZERO,source.transferTo(target,n(1)).amount)
        assertEquals(moved.after,source.snapshotWith(target))
    }
    @Test fun `undeclared units different domains references or scales reject without changing either endpoint`() {
        val source=AtomicEnergyStorage(unit,n(10),n(10))
        val incompatible=listOf(EnergyUnit(ResourceLocation.of("test:mana"),EnergyUnits.JOULE,BigInteger.ONE,n(10000)),
            EnergyUnit(EnergyUnits.ELECTRICAL,ResourceLocation.of("test:other_reference"),BigInteger.ONE,n(10000)),EnergyUnits.jouleQuanta(0))
        for (otherUnit in incompatible) {
            val target=AtomicEnergyStorage(otherUnit,n(10)); val before=source.snapshotWith(target)
            assertFailsWith<IllegalArgumentException> { source.transferTo(target,n(1)) }; assertEquals(before,source.snapshotWith(target))
        }
        val legacy=BoundedEnergyStorage(10,10).atomicStorage
        assertNull(legacy.unit)
        assertFailsWith<IllegalArgumentException> { legacy.transferTo(source,n(1)) }
        assertFailsWith<IllegalArgumentException> { source.transferTo(legacy,n(1),true) }
    }
    @Test fun `wide maximum arithmetic stays exact and invalid quantities reject before mutation`() {
        val maximum=BigInteger.ONE.shiftLeft(128)-BigInteger.ONE
        val source=AtomicEnergyStorage(unit,maximum,maximum); val target=AtomicEnergyStorage(unit,maximum)
        assertEquals(maximum,source.transferTo(target,maximum).committedAmount)
        assertEquals(BigInteger.ZERO,source.amount); assertEquals(maximum,target.amount)
        val empty=AtomicEnergyStorage(unit,BigInteger.ZERO)
        assertEquals(BigInteger.ZERO,target.transferTo(empty,maximum).amount)
        for (invalid in listOf(n(-1),maximum+BigInteger.ONE)) {
            assertFailsWith<IllegalArgumentException> { AtomicEnergyStorage(unit,invalid) }
            assertFailsWith<IllegalArgumentException> { target.insert(invalid) }
            assertFailsWith<IllegalArgumentException> { target.extract(invalid) }
            assertFailsWith<IllegalArgumentException> { target.transferTo(source,invalid) }
        }
        assertEquals(maximum,target.amount)
    }
    @Test fun `native and Fabric legacy constructors persist while typed facades expose the same authoritative state`() {
        BoundedEnergyStorage::class.java.getConstructor(Long::class.javaPrimitiveType,Long::class.javaPrimitiveType)
        FabricEnergyStorage::class.java.getConstructor(Long::class.javaPrimitiveType,Long::class.javaPrimitiveType)
        val native=BoundedEnergyStorage(unit,100,70); val fabric=FabricEnergyStorage(unit,100,5)
        val receipt=native.atomicStorage.transferTo(fabric.atomicStorage,n(40))
        assertEquals(n(40),receipt.committedAmount)
        assertEquals(30L,native.amount); assertEquals(45L,fabric.amount); assertEquals(45L,fabric.hostStorage.amount)
        assertEquals(5L,fabric.extract(5)); assertEquals(n(40),fabric.atomicStorage.amount)
        assertEquals(10L,native.insert(10)); assertEquals(n(40),native.atomicStorage.amount)
    }
    @Test fun `self zero and retired endpoints never create energy and stale stores retain inspectable state`() {
        val source=AtomicEnergyStorage(unit,n(100),n(20)); val target=AtomicEnergyStorage(unit,n(100))
        val before=source.snapshot()
        assertEquals(BigInteger.ZERO,source.transferTo(source,n(10)).amount); assertEquals(before,source.snapshot())
        assertEquals(BigInteger.ZERO,source.transferTo(target,BigInteger.ZERO).amount)
        target.close(); target.close(); val pair=source.snapshotWith(target)
        assertFalse(pair.destination.active)
        assertFailsWith<IllegalStateException> { source.transferTo(target,n(1)) }
        assertFailsWith<IllegalStateException> { target.transferTo(source,n(1),true) }
        assertFailsWith<IllegalStateException> { target.insert(n(1)) }
        assertEquals(pair,source.snapshotWith(target)); assertEquals(n(20),source.amount)
        val replacement=AtomicEnergyStorage(unit,n(100))
        assertNotEquals(target.snapshot().storageId,replacement.snapshot().storageId)
        assertEquals(n(20),source.transferTo(replacement,n(20)).committedAmount)
    }
    @Test fun `opposing and chained transfers conserve every coherent receipt without lock inversion`() {
        val a=AtomicEnergyStorage(unit,n(1000),n(700)); val b=AtomicEnergyStorage(unit,n(1000),n(200)); val c=AtomicEnergyStorage(unit,n(1000),n(100))
        val start=CountDownLatch(1)
        val workers=Executors.newFixedThreadPool(6) { r -> Thread(r,"energy-transfer-test").apply { isDaemon=true } }
        try {
            val directions=listOf(a to b,b to a,b to c,c to b,c to a,a to c)
            val jobs=directions.map { (source,target) -> workers.submit(Callable {
                start.await()
                repeat(1000) {
                    val receipt=source.transferTo(target,n(7))
                    assertEquals(receipt.before.source.amount+receipt.before.destination.amount,receipt.after.source.amount+receipt.after.destination.amount)
                    assertEquals(receipt.amount,receipt.before.source.amount-receipt.after.source.amount)
                    assertEquals(receipt.amount,receipt.after.destination.amount-receipt.before.destination.amount)
                }
            }) }
            start.countDown(); jobs.forEach { it.get(30,TimeUnit.SECONDS) }
            assertEquals(n(1000),a.amount+b.amount+c.amount)
        } finally { workers.shutdownNow() }
    }
    @Test fun `revision overflow on either endpoint rejects the entire proposed commit`() {
        val source=AtomicEnergyStorage(unit,n(100),n(20)); val target=AtomicEnergyStorage(unit,n(100))
        val field=AtomicEnergyStorage::class.java.getDeclaredField("state").apply { isAccessible=true }
        val state=field.get(target)
        state.javaClass.getDeclaredField("revision").apply { isAccessible=true }.setLong(state,Long.MAX_VALUE)
        val before=source.snapshotWith(target)
        assertFailsWith<ArithmeticException> { source.transferTo(target,n(10)) }
        assertEquals(before,source.snapshotWith(target))
        assertFailsWith<ArithmeticException> { target.insert(n(1)) }
        assertEquals(before,source.snapshotWith(target))
    }
}
