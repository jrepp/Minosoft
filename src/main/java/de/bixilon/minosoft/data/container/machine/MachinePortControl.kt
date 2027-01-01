/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Relative to the machine: LEFT/RIGHT are seen when looking at its front, independent of the player camera. */
enum class MachinePortSide { FRONT, LEFT, RIGHT, BACK, TOP, BOTTOM }
enum class MachinePortMode { DISABLED, INPUT, OUTPUT, BIDIRECTIONAL }
enum class MachinePortAction { NEXT, PREVIOUS, DISABLE }
enum class MachinePortKind { ENERGY, ITEM, FLUID, CHEMICAL, HEAT }
/** Purpose is distinct from permission: a container-output route may accept filled containers too. */
enum class MachinePortRole { GENERAL, INPUT, PRIMARY_INPUT, SECONDARY_INPUT, OUTPUT, PRIMARY_OUTPUT, SECONDARY_OUTPUT, COMBINED, POWER_ITEM, AUXILIARY }

/** Immutable replicated port configuration; requests do not predict a new configuration. */
class MachinePortConfiguration(val domain: ResourceLocation, values: List<MachinePortMode>,
    val kind: MachinePortKind = MachinePortKind.ENERGY, roles: List<MachinePortRole> = List(6) { MachinePortRole.GENERAL }, configurableSides: Set<MachinePortSide> = MachinePortSide.entries.toSet()) {
    init {
        require(values.size == MachinePortSide.entries.size) { "Expected six relative port modes." }
        require(roles.size == MachinePortSide.entries.size) { "Expected six relative port roles." }
        require(MachinePortSide.entries.all { it in configurableSides || values[it.ordinal] == MachinePortMode.DISABLED }) { "Fixed-disabled sides cannot expose a resource route." }
    }
    val configurableSides: Set<MachinePortSide> = java.util.Set.copyOf(configurableSides)
    val modes: List<MachinePortMode> = java.util.List.copyOf(values)
    val roles: List<MachinePortRole> = java.util.List.copyOf(roles)
}

interface MachinePortControl {
    /** Begins an optional acknowledged routing subscription for this menu. */
    fun open(container: MachineContainer): Boolean = false
    fun ejection(container: MachineContainer, domain: ResourceLocation): Boolean? = null
    fun toggleEjection(container: MachineContainer, domain: ResourceLocation): Boolean = false
    fun snapshot(container: MachineContainer): MachinePortConfiguration?
    fun configure(container: MachineContainer, side: MachinePortSide, action: MachinePortAction): Boolean
    /** At most eight distinct normalized resource domains, with acknowledged state only. */
    fun configurations(container: MachineContainer): List<MachinePortConfiguration> = listOfNotNull(snapshot(container))
    fun configure(container: MachineContainer, domain: ResourceLocation, side: MachinePortSide, action: MachinePortAction): Boolean =
        snapshot(container)?.domain == domain && configure(container,side,action)
}

/** Immutable acknowledged automatic-output state, bounded before copying source-controlled data. */
class MachineEjectionState(values: Map<ResourceLocation, Boolean>) {
    init { require(values.size <= 8) { "Too many automatic-output domains" } }
    val enabled: Map<ResourceLocation, Boolean> = java.util.Map.copyOf(values)
}
