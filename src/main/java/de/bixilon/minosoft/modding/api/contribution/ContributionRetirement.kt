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

package de.bixilon.minosoft.modding.api.contribution

import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask

/** Exactly-once cleanup; concurrent closers await it, while its own reentrant close cannot deadlock. */
internal class ContributionRetirement(action: () -> Unit) : AutoCloseable {
    @Volatile private var owner: Thread? = null
    private val task = FutureTask<Unit> {
        owner = Thread.currentThread()
        try { action() } finally { owner = null }
    }

    override fun close() {
        if (owner === Thread.currentThread()) return
        task.run()
        var interrupted = false
        try {
            while (true) {
                try {
                    task.get()
                    return
                } catch (_: InterruptedException) {
                    interrupted = true
                } catch (failure: ExecutionException) {
                    throw requireNotNull(failure.cause)
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }
}
