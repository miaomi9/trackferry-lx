package com.trackferry.nativeapp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.trackferry.nativeapp.design.GlassBottomSheet
import com.trackferry.nativeapp.design.LocalGlassBlurEnabled
import com.trackferry.nativeapp.design.LocalHazeState
import com.trackferry.nativeapp.design.ThemePreset
import com.trackferry.nativeapp.design.TrackFerryTheme
import com.trackferry.nativeapp.model.ArtworkPalette
import com.trackferry.nativeapp.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 矮屏上歌曲菜单内容比抽屉高时，要能滚到最后一项「去搜一下」并点到。 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h600dp-xxhdpi", sdk = [34])
class TrackMenuSheetTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun shortScreenScrollsToSearchActionAndClicksIt() {
        val track = Track(
            id = "42",
            title = "海边的信",
            artist = "阿潮 / 小舟 / 南风",
            artistId = "",
            album = "潮汐集",
            albumId = "",
            durationMs = 245_000L,
            artwork = ArtworkPalette(Color(0xFF4F7B82), Color(0xFF28464E), Color(0xFFD8B898)),
            sourcePlatform = "网易云",
            sourceKey = "wyy",
        )
        var searched: Track? = null
        rule.setContent {
            TrackFerryTheme(preset = ThemePreset.Night) {
                CompositionLocalProvider(
                    LocalHazeState provides null,
                    LocalGlassBlurEnabled provides false,
                    LocalListening provides false,
                    LocalMv provides MvEntry(setOf(42L), { _, _ -> }),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        GlassBottomSheet(
                            visible = true,
                            title = track.title,
                            subtitle = "${track.artist}　4:05",
                            onDismiss = {},
                        ) {
                            TrackMenuSheetContent(
                                track = track,
                                targets = emptyList(),
                                playback = com.trackferry.nativeapp.model.PlaybackSnapshot(),
                                onDismiss = {},
                                onSelectTarget = {},
                                onPlayNow = {},
                                onPlayNext = {},
                                onAddToTail = {},
                                onAddToPlaylist = {},
                                onWatchMv = {},
                                onToggleFavorite = {},
                                onOpenVersions = {},
                                onSearchTrack = { searched = it },
                                onViewAlbum = {},
                                onViewArtist = {},
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()

        val search = rule.onNodeWithText("去搜一下", useUnmergedTree = true)
        val rootBottom = rule.onRoot().getUnclippedBoundsInRoot().bottom
        assertTrue("矮屏上「去搜一下」起初应在屏幕外", search.getUnclippedBoundsInRoot().top >= rootBottom)

        search.performScrollTo()
        rule.waitForIdle()
        search.assertIsDisplayed()
        assertTrue("滚到底后应完整露出", search.getUnclippedBoundsInRoot().bottom <= rootBottom)

        search.performClick()
        rule.waitForIdle()
        assertEquals(track.id, searched?.id)
    }
}
