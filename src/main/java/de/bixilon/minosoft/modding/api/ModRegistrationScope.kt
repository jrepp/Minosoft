/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api

import de.bixilon.minosoft.modding.api.contribution.ContributionPublication

/** Owns registrations in reverse acquisition order; cleanup runs outside locks. */
open class ModRegistrationScope : ContributionPublication.Boundary {
    private val lock = Any()
    private val cleanup = ArrayDeque<AutoCloseable>()
    @Volatile var closed = false
        private set

    fun <T : AutoCloseable> own(registration: T): T {
        val rejected = synchronized(lock) {
            if (closed || cleanup.size >= 4096) true else {
                cleanup.addFirst(registration)
                false
            }
        }
        if (rejected) {
            val failure = IllegalStateException("Registration scope is closed or full.")
            try { registration.close() } catch (error: Throwable) { failure.addSuppressed(error) }
            throw failure
        }
        return registration
    }

    override fun close() {
        val pending = synchronized(lock) {
            if (closed) return
            closed = true
            cleanup.toList().also { cleanup.clear() }
        }
        var failure: Throwable? = null
        for (registration in pending) {
            try {
                if (!ContributionPublication.deferRetirement(registration)) registration.close()
            } catch (error: Throwable) {
                val first = failure
                if (first == null) failure = error
                else if (first !== error) first.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }
}
