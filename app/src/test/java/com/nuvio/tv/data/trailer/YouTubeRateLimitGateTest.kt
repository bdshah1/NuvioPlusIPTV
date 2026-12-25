package com.nuvio.tv.data.trailer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeRateLimitGateTest {

    private var now = 1_000_000L
    private val gate = YouTubeRateLimitGate { now }

    @Test
    fun `is open until youtube refuses a request`() {
        assertFalse(gate.isBlocked())
    }

    @Test
    fun `stays blocked for the whole pause, then opens`() {
        val cooldown = gate.onRateLimited()

        assertEquals(YouTubeRateLimitGate.BASE_COOLDOWN_MS, cooldown)
        now += cooldown - 1
        assertTrue(gate.isBlocked())
        now += 1
        assertFalse(gate.isBlocked())
    }

    @Test
    fun `each strike doubles the pause up to the cap`() {
        val pauses = List(7) { gate.onRateLimited() }

        assertEquals(
            listOf(1L, 2L, 4L, 8L, 15L, 15L, 15L).map { it * 60_000L },
            pauses
        )
    }

    @Test
    fun `a success resets the pause`() {
        repeat(3) { gate.onRateLimited() }
        gate.onSuccess()

        assertFalse(gate.isBlocked())
        assertEquals(YouTubeRateLimitGate.BASE_COOLDOWN_MS, gate.onRateLimited())
    }

    @Test
    fun `honors larger retry-after without shortening provider delay`() {
        val thirtyMinutesMs = 30 * 60_000L
        val cooldown = gate.onRateLimited(retryAfterMs = thirtyMinutesMs)

        assertEquals(thirtyMinutesMs, cooldown)
        assertTrue(gate.isBlocked())
        now += thirtyMinutesMs - 1
        assertTrue(gate.isBlocked())
        now += 1
        assertFalse(gate.isBlocked())
    }

    @Test
    fun `uses baseline exponential cooldown when retry-after is smaller`() {
        val cooldown = gate.onRateLimited(retryAfterMs = 5_000L)

        assertEquals(YouTubeRateLimitGate.BASE_COOLDOWN_MS, cooldown)
    }

    @Test
    fun `parses numeric and http-date retry-after headers`() {
        assertEquals(120_000L, YouTubeRateLimitGate.parseRetryAfterMs("120", wallNowMs = 1_000_000L))
        assertEquals(null, YouTubeRateLimitGate.parseRetryAfterMs("0", wallNowMs = 1_000_000L))
        assertEquals(null, YouTubeRateLimitGate.parseRetryAfterMs("invalid", wallNowMs = 1_000_000L))

        val wallNowMs = 1_700_000_000_000L
        val futureHttpDate = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(
            java.time.Instant.ofEpochMilli(wallNowMs + 90_000L).atZone(java.time.ZoneOffset.UTC)
        )
        assertEquals(90_000L, YouTubeRateLimitGate.parseRetryAfterMs(futureHttpDate, wallNowMs = wallNowMs))
    }

    @Test
    fun `success only resets when attempt predates no new strike`() {
        val staleEpoch = gate.currentEpoch()
        gate.onRateLimited()

        // Success from an attempt started before the strike must not clear the cooldown.
        gate.onSuccess(attemptEpoch = staleEpoch)
        assertTrue(gate.isBlocked())

        // Success from the current epoch clears the cooldown.
        gate.onSuccess(attemptEpoch = gate.currentEpoch())
        assertFalse(gate.isBlocked())
    }

    @Test
    fun `handles negative monotonic time without false block`() {
        var negativeNow = -500_000L
        val negativeGate = YouTubeRateLimitGate { negativeNow }

        assertFalse(negativeGate.isBlocked())
        assertEquals(0L, negativeGate.remainingMs())

        val cooldown = negativeGate.onRateLimited()
        assertEquals(YouTubeRateLimitGate.BASE_COOLDOWN_MS, cooldown)
        assertTrue(negativeGate.isBlocked())

        negativeNow += cooldown - 1
        assertTrue(negativeGate.isBlocked())
        negativeNow += 1
        assertFalse(negativeGate.isBlocked())
        assertEquals(0L, negativeGate.remainingMs())
    }

    @Test
    fun `saturates huge numeric retry-after and deadline without overflow`() {
        val hugeRetryAfterMs = YouTubeRateLimitGate.parseRetryAfterMs(
            "99999999999999999999999999999",
            wallNowMs = 1_000_000L
        )
        assertEquals(Long.MAX_VALUE, hugeRetryAfterMs)

        val nearMaxGate = YouTubeRateLimitGate { Long.MAX_VALUE - 10_000L }
        val cooldown = nearMaxGate.onRateLimited(retryAfterMs = hugeRetryAfterMs)
        assertEquals(10_000L, cooldown)
        assertTrue(nearMaxGate.isBlocked())
        assertEquals(10_000L, nearMaxGate.remainingMs())
    }
}
