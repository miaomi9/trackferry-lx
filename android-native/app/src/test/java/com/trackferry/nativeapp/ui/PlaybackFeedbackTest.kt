package com.trackferry.nativeapp.ui

import androidx.compose.ui.graphics.Color
import com.trackferry.nativeapp.model.ArtworkPalette
import com.trackferry.nativeapp.model.PlaybackNotice
import com.trackferry.nativeapp.model.PlaybackSnapshot
import com.trackferry.nativeapp.model.Track
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackFeedbackTest {
    private val song = Track("1", "歌", "", "", "", "", 1000L,
        artwork = ArtworkPalette(Color.Red, Color.White, Color.Black))

    @Test fun nextRequiresTwoLocalSongsButRemoteListsCanBePartial() {
        val single = PlaybackSnapshot(queue = listOf(song))
        assertFalse(single.canSkipFromBar())
        assertTrue(single.copy(queue = listOf(song, song.copy(id = "2"))).canSkipFromBar())
        assertTrue(single.copy(outputTargetId = "speaker").canSkipFromBar())
    }

    @Test fun errorsAndActionsStayLongerThanSuccess() {
        val action = PlaybackNotice.Action("重试") {}
        assertEquals(3_500L, PlaybackNotice("", false).durationMs)
        assertEquals(12_000L, PlaybackNotice("", true).durationMs)
        assertEquals(12_000L, PlaybackNotice("", false, action).durationMs)
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNeverShownAsAnError() {
        playbackResult { throw CancellationException() }
    }
}
