/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.energy

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.math.BigInteger

/** One stored quantum equals numerator/denominator reference units in one explicit energy domain. */
class EnergyUnit(val domain: ResourceLocation, val referenceUnit: ResourceLocation, numerator: BigInteger, denominator: BigInteger) {
    val numerator: BigInteger
    val denominator: BigInteger
    init {
        require(domain.toString().length <= 256 && referenceUnit.toString().length <= 256)
        require(numerator.signum() > 0 && denominator.signum() > 0 && numerator.bitLength() <= 128 && denominator.bitLength() <= 128)
        val divisor = numerator.gcd(denominator)
        this.numerator = numerator/divisor; this.denominator = denominator/divisor
    }
    override fun equals(other: Any?) = other is EnergyUnit && domain == other.domain && referenceUnit == other.referenceUnit &&
        numerator == other.numerator && denominator == other.denominator
    override fun hashCode() = java.util.Objects.hash(domain,referenceUnit,numerator,denominator)
}

object EnergyUnits {
    val ELECTRICAL = ResourceLocation.of("minosoft:electrical_energy")
    val JOULE = ResourceLocation.of("minosoft:joule")
    fun jouleQuanta(decimalPlaces: Int): EnergyUnit {
        require(decimalPlaces in 0..8)
        return EnergyUnit(ELECTRICAL,JOULE,BigInteger.ONE,BigInteger.TEN.pow(decimalPlaces))
    }
}
