package com.nuvio.tv.data.trailer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class InAppYouTubeExtractorTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `stops at first explicit json bot challenge without trying other clients`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"INNERTUBE_API_KEY":"test-key","VISITOR_DATA":"v1"}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you're not a bot"}}"""
                )
        )

        val client = OkHttpClient()
        val extractor = InAppYouTubeExtractor(
            canDecodeVideo = { _, _, _, _ -> true },
            callFactory = client,
            monotonicNowMs = { 10_000L },
            wallNowMs = { 1_700_000_000_000L },
            baseUrl = server.url("").toString().trimEnd('/')
        )

        val result = extractor.extractPlaybackSource("https://www.youtube.com/watch?v=dQw4w9WgXcQ")

        assertNull(result)
        assertTrue(extractor.isRateLimited())
        assertEquals(YouTubeRateLimitGate.BASE_COOLDOWN_MS, extractor.rateLimitRemainingMs())
        // 1 watch GET + 1 player POST (did not try android or ios after visionos bot challenge)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `queued callers abort without network or doubling cooldown after first challenge`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"INNERTUBE_API_KEY":"test-key","VISITOR_DATA":"v1"}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .addHeader("Retry-After", "120")
        )

        val extractor = InAppYouTubeExtractor(
            canDecodeVideo = { _, _, _, _ -> true },
            callFactory = OkHttpClient(),
            monotonicNowMs = { 50_000L },
            wallNowMs = { 1_700_000_000_000L },
            baseUrl = server.url("").toString().trimEnd('/')
        )

        val results = listOf(
            async { extractor.extractPlaybackSource("https://www.youtube.com/watch?v=dQw4w9WgXcQ") },
            async { extractor.extractPlaybackSource("https://www.youtube.com/watch?v=abcdefghijk") }
        ).awaitAll()

        assertTrue(results.all { it == null })
        assertTrue(extractor.isRateLimited())
        // Cooldown must reflect 120s Retry-After from single strike, not doubled by queued caller.
        assertEquals(120_000L, extractor.rateLimitRemainingMs())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `enforces minimum 1000ms monotonic start spacing between control requests`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"INNERTUBE_API_KEY":"test-key","VISITOR_DATA":"v1"}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "playabilityStatus":{"status":"OK"},
                      "streamingData":{
                        "adaptiveFormats":[
                          {"itag":137,"url":"https://example.com/video.mp4","mimeType":"video/mp4; codecs=\"avc1.640028\"","height":1080,"width":1920,"fps":30,"bitrate":2000000},
                          {"itag":140,"url":"https://example.com/audio.m4a","mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":128000}
                        ]
                      }
                    }
                    """.trimIndent()
                )
        )

        val startTimes = mutableListOf<Long>()
        val realClient = OkHttpClient()
        val recordingFactory = Call.Factory { request ->
            startTimes += System.nanoTime() / 1_000_000L
            realClient.newCall(request)
        }

        val extractor = InAppYouTubeExtractor(
            canDecodeVideo = { _, _, _, _ -> true },
            callFactory = recordingFactory,
            baseUrl = server.url("").toString().trimEnd('/')
        )

        val source = extractor.extractPlaybackSource("https://www.youtube.com/watch?v=dQw4w9WgXcQ")

        assertNotNull(source)
        assertEquals(2, startTimes.size)
        val deltaMs = startTimes[1] - startTimes[0]
        assertTrue("Expected >= 950ms spacing, was ${deltaMs}ms", deltaMs >= 950L)
    }

    @Test
    fun `coroutine cancellation cancels in-flight okhttp call and propagates`() = runBlocking {
        val inFlight = CompletableDeferred<Unit>()
        val cancelled = AtomicBoolean(false)
        val callCount = AtomicInteger(0)

        val fakeFactory = Call.Factory { request ->
            callCount.incrementAndGet()
            object : Call {
                private val isCanceledFlag = AtomicBoolean(false)
                private val isExecutedFlag = AtomicBoolean(false)
                override fun request(): Request = request
                override fun execute(): Response = throw UnsupportedOperationException()
                override fun enqueue(responseCallback: Callback) {
                    isExecutedFlag.set(true)
                    inFlight.complete(Unit)
                }
                override fun cancel() {
                    isCanceledFlag.set(true)
                    cancelled.set(true)
                }
                override fun isExecuted(): Boolean = isExecutedFlag.get()
                override fun isCanceled(): Boolean = isCanceledFlag.get()
                override fun clone(): Call = this
                override fun timeout(): okio.Timeout = okio.Timeout.NONE
            }
        }

        val extractor = InAppYouTubeExtractor(
            canDecodeVideo = { _, _, _, _ -> true },
            callFactory = fakeFactory,
            baseUrl = "https://example.invalid"
        )

        val caughtCancellation = AtomicBoolean(false)
        val job = launch {
            try {
                extractor.extractPlaybackSource("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            } catch (_: CancellationException) {
                caughtCancellation.set(true)
            }
        }

        withTimeout(2_000L) {
            inFlight.await()
        }
        job.cancel()
        job.join()

        assertTrue(cancelled.get())
        assertTrue(caughtCancellation.get())
        assertEquals(1, callCount.get())
    }
}
