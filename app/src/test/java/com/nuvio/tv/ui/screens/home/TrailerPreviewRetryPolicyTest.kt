package com.nuvio.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerPreviewRetryPolicyTest {
    @Test fun currentFocusOwnsTheLookupUntilFocusChanges() {
        assertTrue(coalesceTrailerPreview("a", "a"))
        assertFalse(coalesceTrailerPreview("a", "b"))
        assertFalse(coalesceTrailerPreview(null, "a"))
    }

    @Test fun previewDwellIsOneSecond() {
        assertEquals(820L, TRAILER_PREVIEW_FOCUS_DWELL_MS)
    }

    @Test fun failureBackoffRespectsTheSharedCooldown() {
        assertEquals(60_000L, trailerPreviewFailureBackoffMs(0))
        assertEquals(900_250L, trailerPreviewFailureBackoffMs(900_000L))
    }
}
