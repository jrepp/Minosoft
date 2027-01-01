/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.modding.runtime.lifecycle

import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication

/**
 * Serializes acquisition and retirement, with identity-owned leases and rollback.
 * Callbacks run outside the state lock. This does not make constituent registries
 * atomically visible: callers must still activate at a host safe point.
 */
class ModActivationSlot<S : ModRegistrationScope, T : Any>(private val createScope: () -> S) {
    private enum class Phase { EMPTY, ACTIVATING, ACTIVE, RETIRING, FAILED }
    private class IncompleteCleanup : IllegalStateException("Mod activation cleanup was incomplete; restart the host before activating another pack.")
    private val lock = Any()
    private var phase = Phase.EMPTY
    private var active: Activation? = null

    inner class Activation internal constructor(val value: T, internal val scope: S) : ContributionPublication.Boundary {
        override fun close() = retire(this)
    }

    fun activate(acquire: (S) -> T): Activation {
        synchronized(lock) {
            check(phase == Phase.EMPTY) { "Mod activation slot is $phase; it must be empty before activation." }
            phase = Phase.ACTIVATING
        }
        var scope: S? = null
        try {
            val owned = createScope().also { scope = it }
            val candidate = Activation(ContributionPublication.shared.prepare { acquire(owned) }, owned)
            synchronized(lock) {
                active = candidate
                phase = Phase.ACTIVE
            }
            return candidate
        } catch (failure: Throwable) {
            var cleanupFailed = failure.suppressed.any { it is IncompleteCleanup } || ContributionPublication.cleanupIncomplete(failure)
            try { scope?.close() } catch (cleanup: Throwable) {
                cleanupFailed = true
                if (cleanup !== failure) failure.addSuppressed(cleanup)
            }
            if (cleanupFailed) markIncomplete(failure)
            synchronized(lock) { phase = if (cleanupFailed) Phase.FAILED else Phase.EMPTY }
            throw failure
        }
    }

    fun current(): Activation? = synchronized(lock) { active }

    /** Explicit administrative stop; a busy owner rejects rather than racing acquisition. */
    fun closeCurrent() {
        val owned = synchronized(lock) {
            check(phase == Phase.EMPTY || phase == Phase.ACTIVE) { "Mod activation slot is $phase." }
            active
        }
        owned?.close()
    }

    private fun retire(activation: Activation) {
        synchronized(lock) {
            if (active !== activation) return
            active = null
            phase = Phase.RETIRING
        }
        try {
            ContributionPublication.shared.withdraw({ activation.scope.close() }) { failure ->
                synchronized(lock) { phase = if (failure == null) Phase.EMPTY else Phase.FAILED }
            }
        } catch (failure: Throwable) {
            markIncomplete(failure)
            synchronized(lock) { phase = Phase.FAILED }
            throw failure
        }
    }

    private fun markIncomplete(failure: Throwable) {
        if (failure.suppressed.none { it is IncompleteCleanup }) failure.addSuppressed(IncompleteCleanup())
    }
}
