package com.nuvio.tv.data.trailer

import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.local.TrailerSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TrailerApi
import com.nuvio.tv.data.remote.api.TrailerResponse
import com.nuvio.tv.domain.model.TmdbSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Response
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class TrailerServiceTest {

    private val trailerApi = mockk<TrailerApi>()
    private val tmdbApi = mockk<TmdbApi>()
    private val extractor = mockk<InAppYouTubeExtractor>()
    private val tmdbSettingsDataStore = mockk<TmdbSettingsDataStore>()
    private val tmdbService = mockk<TmdbService>()
    private val fixedClock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `skips backend fallback when unconfigured`() = runTest {
        assumeTrue(AppFeaturePolicy.youTubeTrailerPlaybackEnabled)
        every { tmdbSettingsDataStore.settings } returns MutableStateFlow(TmdbSettings(language = "en", useTrailers = true))
        coEvery { extractor.extractPlaybackSource(any(), any()) } returns null

        val service = TrailerService(
            trailerApi = trailerApi,
            tmdbApi = tmdbApi,
            inAppYouTubeExtractor = extractor,
            tmdbSettingsDataStore = tmdbSettingsDataStore,
            tmdbService = tmdbService,
            clock = fixedClock,
            isBackendFallbackConfigured = { false }
        )

        val result = service.getTrailerPlaybackSourceFromYouTubeUrl(
            youtubeUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = "Example"
        )

        assertNull(result)
        coVerify(exactly = 0) { trailerApi.getTrailer(any(), any(), any()) }
    }

    @Test
    fun `uses backend fallback when configured and caches result`() = runTest {
        assumeTrue(AppFeaturePolicy.youTubeTrailerPlaybackEnabled)
        every { tmdbSettingsDataStore.settings } returns MutableStateFlow(TmdbSettings(language = "en", useTrailers = true))
        coEvery { extractor.extractPlaybackSource(any(), any()) } returns null
        coEvery { trailerApi.getTrailer(any(), any(), any()) } returns Response.success(
            TrailerResponse(url = "https://cdn.example.com/trailer.mp4")
        )

        val service = TrailerService(
            trailerApi = trailerApi,
            tmdbApi = tmdbApi,
            inAppYouTubeExtractor = extractor,
            tmdbSettingsDataStore = tmdbSettingsDataStore,
            tmdbService = tmdbService,
            clock = fixedClock,
            isBackendFallbackConfigured = { true }
        )

        val first = service.getTrailerPlaybackSourceFromYouTubeUrl(
            youtubeUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = "Example"
        )
        val second = service.getTrailerPlaybackSourceFromYouTubeUrl(
            youtubeUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = "Example"
        )

        assertEquals("https://cdn.example.com/trailer.mp4", first?.videoUrl)
        assertEquals("https://cdn.example.com/trailer.mp4", second?.videoUrl)
        coVerify(exactly = 1) { trailerApi.getTrailer(any(), any(), any()) }
    }
}
