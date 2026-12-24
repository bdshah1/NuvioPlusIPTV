package com.nuvio.tv.ui.screens.home

// The active focus keeps ownership after a miss until the caller cancels or moves focus.
internal fun coalesceTrailerPreview(activeId: String?, itemId: String): Boolean = activeId == itemId

internal fun trailerPreviewFailureBackoffMs(cooldownRemainingMs: Long): Long =
    maxOf(60_000L, cooldownRemainingMs + 250L)

// The Home pipeline adds its existing 180 ms debounce: 820 + 180 = 1,000 ms.
internal const val TRAILER_PREVIEW_FOCUS_DWELL_MS = 820L
