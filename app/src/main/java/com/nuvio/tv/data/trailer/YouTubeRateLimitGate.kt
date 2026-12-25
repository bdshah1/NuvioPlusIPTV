package com.nuvio.tv.data.trailer

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Stops YouTube extraction for a while once YouTube starts refusing requests (HTTP 429 or
 * the "confirm you're not a bot" check). Every request made while blocked keeps the block
 * going, so backing off is the only way out. Each strike doubles the pause, up to
 * [MAX_COOLDOWN_MS] (or longer if the provider sends a larger Retry-After); a successful
 * extraction from an attempt that predates no new strike resets it.
 */
internal class YouTubeRateLimitGate(
    private val now: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) }
) {
    private var strikes = 0
    private var blockedUntil: Long? = null
    private var epoch = 0L

    @Synchronized
    fun isBlocked(): Boolean {
        val until = blockedUntil ?: return false
        return now() < until
    }

    @Synchronized
    fun remainingMs(): Long {
        val until = blockedUntil ?: return 0L
        val currentNow = now()
        return if (until <= currentNow) 0L else saturatingSub(until, currentNow)
    }

    @Synchronized
    fun currentEpoch(): Long = epoch

    /** Starts (or extends) the pause and returns its length. */
    @Synchronized
    fun onRateLimited(retryAfterMs: Long? = null): Long {
        strikes++
        epoch++
        val exponentialCooldown = (BASE_COOLDOWN_MS shl (strikes - 1).coerceAtMost(MAX_DOUBLINGS))
            .coerceAtMost(MAX_COOLDOWN_MS)
        val cooldown = if (retryAfterMs != null && retryAfterMs > 0L) {
            maxOf(exponentialCooldown, retryAfterMs)
        } else {
            exponentialCooldown
        }
        val currentNow = now()
        val candidateUntil = saturatingAdd(currentNow, cooldown)
        val currentUntil = blockedUntil
        if (currentUntil == null || candidateUntil > currentUntil) {
            blockedUntil = candidateUntil
        }
        val activeUntil = blockedUntil ?: return 0L
        return if (activeUntil <= currentNow) 0L else saturatingSub(activeUntil, currentNow)
    }

    @Synchronized
    fun onSuccess(attemptEpoch: Long? = null) {
        if (attemptEpoch != null && attemptEpoch != epoch) return
        strikes = 0
        blockedUntil = null
    }

    companion object {
        const val BASE_COOLDOWN_MS = 60_000L
        const val MAX_COOLDOWN_MS = 15 * 60_000L
        private const val MAX_DOUBLINGS = 4

        private fun saturatingAdd(base: Long, positiveDelta: Long): Long {
            return if (base > Long.MAX_VALUE - positiveDelta) Long.MAX_VALUE else base + positiveDelta
        }

        private fun saturatingSub(until: Long, currentNow: Long): Long {
            return if (currentNow < 0L && until > Long.MAX_VALUE + currentNow) {
                Long.MAX_VALUE
            } else {
                until - currentNow
            }
        }

        internal fun parseRetryAfterMs(
            headerValue: String?,
            wallNowMs: Long = System.currentTimeMillis()
        ): Long? {
            val trimmed = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (trimmed.all { it in '0'..'9' }) {
                val seconds = trimmed.toLongOrNull() ?: return Long.MAX_VALUE
                if (seconds <= 0L) return null
                return if (seconds > Long.MAX_VALUE / 1000L) Long.MAX_VALUE else seconds * 1000L
            }
            trimmed.toLongOrNull()?.let { seconds ->
                if (seconds <= 0L) return null
                return if (seconds > Long.MAX_VALUE / 1000L) Long.MAX_VALUE else seconds * 1000L
            }
            return runCatching {
                val targetMs = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli()
                if (targetMs > wallNowMs) saturatingSub(targetMs, wallNowMs) else null
            }.getOrNull()
        }
    }
}
