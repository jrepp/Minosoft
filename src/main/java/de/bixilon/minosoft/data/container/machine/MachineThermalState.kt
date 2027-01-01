/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

/** Temperature and signed temperature change rates, distinct from stored electrical energy. */
data class MachineThermalState(val temperatureKelvin: Double, val transferKelvinPerTick: Double, val environmentKelvinPerTick: Double) {
    init {
        require(temperatureKelvin.isFinite() && temperatureKelvin >= 0.0)
        require(transferKelvinPerTick.isFinite() && environmentKelvinPerTick.isFinite())
    }
}
