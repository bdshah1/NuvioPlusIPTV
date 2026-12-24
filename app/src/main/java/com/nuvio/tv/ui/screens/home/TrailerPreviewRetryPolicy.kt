package com.nuvio.tv.ui.screens.home

/** A duplicate focus leaves the currently resolving request untouched. */
internal fun coalesceTrailerPreview(activeId: String?, itemId: String, jobActive: Boolean): Boolean =
    jobActive && activeId == itemId

/** Bounded retry delays always respect the extractor's independently managed cooldown. */
internal fun trailerPreviewRetryDelay(attempt: Int, cooldownRemainingMs: Long): Long {
    require(attempt in 1..3)
    return maxOf(60_000L shl (attempt - 1), cooldownRemainingMs + 250L)
}

internal fun trailerPreviewFocusDwellMs(delaySeconds: Int): Long =
    (delaySeconds.coerceAtLeast(0) * 1000L).coerceAtLeast(150L)
