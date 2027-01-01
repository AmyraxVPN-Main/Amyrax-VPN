package com.amyrax.app.ui

import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay

/**
 * Waits between two pictures of a slow movement. Asking for a frame each time would draw the window twice on a desktop,
 * so it only sleeps; now and then it asks all the same, because that request stands still while nobody can see the page.
 */
internal class CalmClock {
    private var turns = 0

    suspend fun next(pauseMs: Long): Long {
        delay(pauseMs)
        if (++turns % ASK_EVERY == 0) withFrameNanos { }
        return System.nanoTime()
    }

    private companion object {
        const val ASK_EVERY = 16
    }
}

/** What has passed since the picture before; a page that was away continues where it was. */
internal fun secondsBetween(last: Long, now: Long): Float =
    if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceIn(0f, 0.2f)
