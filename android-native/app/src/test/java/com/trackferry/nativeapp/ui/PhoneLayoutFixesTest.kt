package com.trackferry.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.trackferry.nativeapp.data.SandboxRepository
import com.trackferry.nativeapp.design.DesignTokens
import com.trackferry.nativeapp.design.ThemePreset
import com.trackferry.nativeapp.design.TrackFerryTheme
import com.trackferry.nativeapp.network.FolderNodePayload
import com.trackferry.nativeapp.network.FolderTreePayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h740dp-xhdpi", sdk = [35], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLayoutFixesTest {
    @get:Rule val rule = createComposeRule()

    @Test fun songCreditsStayOnOneTightLine() {
        val base = SandboxRepository().library.value.tracks.first()
        val short = base.copy(id = "1", artist = "阿木", album = "不染", albumId = "a")
        val long = base.copy(id = "2", artist = "Ann / 云舟", album = "很长很长的现场专辑名".repeat(6), albumId = "b")
        val opened = mutableListOf<LibraryRoute>()
        rule.setContent {
            TrackFerryTheme(ThemePreset.Mist) {
                androidx.compose.runtime.CompositionLocalProvider(LocalLibraryOpen provides { opened.add(it) }) {
                    Column(Modifier.width(220.dp)) {
                        listOf(short, long).forEach { Box(Modifier.testTag(it.id)) { LibraryCredits(it.artist, it, showAlbum = true) } }
                    }
                }
            }
        }
        fun text(value: String) = rule.onNodeWithText(value, useUnmergedTree = true)
        fun line(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        assertEquals(line("1").height.value, line("2").height.value, 0.5f)
        val gap = text(short.album).getUnclippedBoundsInRoot().left - text(short.artist).getUnclippedBoundsInRoot().right
        assertEquals(DesignTokens.Layout.spaceXlDp.value, gap.value, 1f)
        val laid = mutableListOf<TextLayoutResult>()
        text(long.album).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(laid) }
        assertTrue(laid.single().lineCount == 1 && laid.single().isLineEllipsized(0))
        text(short.artist).performClick()
        text(short.album).performClick()
        rule.runOnIdle {
            assertEquals(short.artist, (opened[0] as LibraryRoute.ArtistDetail).name)
            assertEquals(LibraryRoute.AlbumDetail("a"), opened[1])
        }
    }

    /** 抽屉开在自己的窗口里，后画的底栏也盖不住；返回键只关抽屉。 */
    @Test fun folderTreeCoversTheDockAndBackClosesIt() {
        val nodes = listOf(FolderNodePayload("root", name = "音乐")) +
            (1..30).map { FolderNodePayload("n$it", parentId = "root", name = "目录 $it") }
        val open = androidx.compose.runtime.mutableStateOf(true)
        var picked = ""
        var dock = 0
        rule.setContent {
            TrackFerryTheme(ThemePreset.Mist) {
                Box(Modifier.fillMaxSize()) {
                    if (open.value) FolderTreeSheet(FolderTreePayload(available = true, rootId = "root", nodes = nodes), "n30",
                        { open.value = false }, { picked = it }, {})
                    Box(Modifier.align(Alignment.BottomCenter)) { FloatingLiquidDock(RootTab.Library, {}, { dock++ }) }
                }
            }
        }
        rule.onNodeWithText("目录 30").assertIsDisplayed().performTouchInput { click() }
        rule.runOnIdle { assertEquals("n30", picked); assertEquals(0, dock) }
        rule.runOnIdle { (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.runOnIdle { assertTrue(!open.value) }
    }

    @Test fun scrolledContentLeavesTheTopBarClear() {
        lateinit var view: android.view.View
        rule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            Box(Modifier.fillMaxSize().background(Color.Blue)) {
                LazyColumn(Modifier.fillMaxSize().fadeUnderTopBar()) {
                    item { Box(Modifier.fillParentMaxSize().background(Color.White)) }
                }
            }
        }
        rule.waitForIdle()
        val shot = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(shot)) }
        fun at(y: Int) = shot.getPixel(shot.width / 2, (y * 2).coerceAtMost(shot.height - 1))
        assertEquals(android.graphics.Color.BLUE, at(40))
        assertEquals(android.graphics.Color.WHITE, at(100))
        // 从背景到内容逐点过渡，没有一条硬边
        val reds = (44..66).map { android.graphics.Color.red(at(it)) }
        assertTrue(reds.toString(), reds.zipWithNext().all { (a, b) -> b - a in 0..24 })
    }

    @Test fun serverTimesNeverShowTheRawText() {
        val now = java.time.Instant.now()
        assertEquals("5 分钟前", agoOf(now.minusSeconds(300).toString()))
        assertTrue('T' !in agoOf("2026-12-19T03:07:40.846736763Z"))
        assertEquals("", agoOf("0001-01-01T00:00:00Z"))
        assertEquals("", agoOf("看不懂"))
    }
}
