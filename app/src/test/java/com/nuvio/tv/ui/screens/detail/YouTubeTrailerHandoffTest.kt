package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaTrailer
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeTrailerHandoffTest {

    @Test
    fun `normalizeValidatedYouTubeVideoId accepts exact 11-char ids and trims whitespace`() {
        assertEquals("dQw4w9WgXcQ", normalizeValidatedYouTubeVideoId("  dQw4w9WgXcQ \n"))
        assertEquals("aB3_xY9-z12", normalizeValidatedYouTubeVideoId("aB3_xY9-z12"))
    }

    @Test
    fun `normalizeValidatedYouTubeVideoId rejects invalid or non-id strings`() {
        assertNull(normalizeValidatedYouTubeVideoId(null))
        assertNull(normalizeValidatedYouTubeVideoId("   "))
        assertNull(normalizeValidatedYouTubeVideoId("shortId"))
        assertNull(normalizeValidatedYouTubeVideoId("tooLongYouTubeId123"))
        assertNull(normalizeValidatedYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(normalizeValidatedYouTubeVideoId("dQw4w9WgXcQ&t=1"))
        assertNull(normalizeValidatedYouTubeVideoId("dQw4w9Wg/cQ"))
    }

    @Test
    fun `buildYouTubeWatchUrl builds official watch url only for validated ids`() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            buildYouTubeWatchUrl(" dQw4w9WgXcQ ")
        )
        assertNull(buildYouTubeWatchUrl("invalid"))
    }

    @Test
    fun `firstUsableYouTubeTrailerId prefers valid trailerYtIds then trailers list`() {
        val meta = minimalMeta(
            trailerYtIds = listOf("bad", "  abcDEF123_- "),
            trailers = listOf(MetaTrailer(type = "Trailer", ytId = "zzzzzzzzzzz"))
        )
        assertEquals("abcDEF123_-", meta.firstUsableYouTubeTrailerId())

        val fallbackMeta = minimalMeta(
            trailerYtIds = listOf("not-valid"),
            trailers = listOf(
                MetaTrailer(type = "Trailer", ytId = "invalid"),
                MetaTrailer(type = "Trailer", ytId = " 1234567890a ")
            )
        )
        assertEquals("1234567890a", fallbackMeta.firstUsableYouTubeTrailerId())

        val noneMeta = minimalMeta(
            trailerYtIds = listOf("https://youtube.com/watch?v=dQw4w9WgXcQ"),
            trailers = listOf(MetaTrailer(type = "Trailer", url = "https://example.com/trailer.mp4"))
        )
        assertNull(noneMeta.firstUsableYouTubeTrailerId())
    }

    private fun minimalMeta(
        trailerYtIds: List<String> = emptyList(),
        trailers: List<MetaTrailer> = emptyList()
    ): Meta = Meta(
        id = "tt1234567",
        type = ContentType.MOVIE,
        name = "Test Movie",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = "2024",
        imdbRating = null,
        genres = emptyList(),
        runtime = null,
        director = emptyList(),
        cast = emptyList(),
        videos = emptyList(),
        country = null,
        awards = null,
        language = null,
        links = emptyList(),
        trailerYtIds = trailerYtIds,
        trailers = trailers
    )
}
