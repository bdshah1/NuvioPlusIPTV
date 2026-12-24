package com.nuvio.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerPreviewRetryPolicyTest {
    @Test fun duplicateFocusDoesNotInvalidateActiveRequest() {
        assertTrue(coalesceTrailerPreview("a", "a", true))
        assertFalse(coalesceTrailerPreview("a", "b", true))
        assertFalse(coalesceTrailerPreview("a", "a", false))
    }

    @Test fun previewDwellIsOneSecond() {
        assertEquals(820L, TRAILER_PREVIEW_FOCUS_DWELL_MS)
    }

    @Test fun retriesAreBoundedAndRespectTheSharedCooldown() {
        assertEquals(60_000L, trailerPreviewRetryDelay(1, 0))
        assertEquals(120_000L, trailerPreviewRetryDelay(2, 0))
        assertEquals(240_000L, trailerPreviewRetryDelay(3, 0))
        assertEquals(900_250L, trailerPreviewRetryDelay(1, 900_000L))
    }
}
