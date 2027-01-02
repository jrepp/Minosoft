/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

/** Trusted extensions can fail independently. Never retry a possibly side-effecting operation. */
internal class RecipeCallback(private val owner: String) {
    private val failed = AtomicBoolean()

    fun <T> run(fallback: T, action: () -> T): T {
        if (failed.get()) return fallback
        val error = try {
            return action()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: RuntimeException) {
            failure
        } catch (failure: AssertionError) {
            failure
        } catch (failure: LinkageError) {
            failure
        }
        if (failed.compareAndSet(false, true)) {
            Log.log(LogMessageType.MOD_LOADING, LogLevels.WARN) {
                "Disabled recipe callback $owner until re-registration (${error.javaClass.name})"
            }
        }
        return fallback
    }
}
