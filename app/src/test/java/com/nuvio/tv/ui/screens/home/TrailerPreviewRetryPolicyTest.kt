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

    @Test fun previewDwellUsesConfiguredSecondsWithMinimumDebounce() {
        assertEquals(150L, trailerPreviewFocusDwellMs(-1))
        assertEquals(150L, trailerPreviewFocusDwellMs(0))
        assertEquals(2_000L, trailerPreviewFocusDwellMs(2))
    }

    @Test fun retriesAreBoundedAndRespectTheSharedCooldown() {
        assertEquals(60_000L, trailerPreviewRetryDelay(1, 0))
        assertEquals(120_000L, trailerPreviewRetryDelay(2, 0))
        assertEquals(240_000L, trailerPreviewRetryDelay(3, 0))
        assertEquals(900_250L, trailerPreviewRetryDelay(1, 900_000L))
    }
}
