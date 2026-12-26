package com.trackferry.nativeapp.ui

import androidx.compose.ui.graphics.Color
import com.trackferry.nativeapp.core.ListRules
import com.trackferry.nativeapp.data.NetworkRepository
import com.trackferry.nativeapp.model.ArtworkPalette
import com.trackferry.nativeapp.model.LibrarySnapshot
import com.trackferry.nativeapp.model.Track
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QueueAndAllSongsTest {

    @Test
    fun loopAtLastOrSecondLastHidesReorderEntry() {
        // 5 首歌顺序循环：ListRules.upcoming 在最后一首和倒数第二首都返回 4 首，但实际在当前之后可排序的不足 2 首
        assertEquals(4, ListRules.upcoming(5, 4, "loop").size)
        assertEquals(emptyList<Int>(), reorderableQueueIndices(5, 4))
        assertFalse(showQueueReorderButton(queueSize = 5, currentIndex = 4, editingOrder = false))

        assertEquals(4, ListRules.upcoming(5, 3, "loop").size)
        assertEquals(listOf(4), reorderableQueueIndices(5, 3))
        assertFalse(showQueueReorderButton(queueSize = 5, currentIndex = 3, editingOrder = false))

        // 当前之后至少有 2 首歌时，显示「调整顺序」
        assertEquals(listOf(3, 4), reorderableQueueIndices(5, 2))
        assertTrue(showQueueReorderButton(queueSize = 5, currentIndex = 2, editingOrder = false))
    }

    @Test
    fun editingModeAlwaysKeepsFinishButtonEvenWhenTailShrinks() {
        assertTrue(showQueueReorderButton(queueSize = 5, currentIndex = 4, editingOrder = true))
        assertTrue(showQueueReorderButton(queueSize = 5, currentIndex = 3, editingOrder = true))
        assertTrue(showQueueReorderButton(queueSize = 1, currentIndex = 0, editingOrder = true))
    }

    @Test
    fun offlineMirrorAllSongsPagesFullLibraryAndDisablesNameSort() = runBlocking {
        val totalTracks = 230
        val allTracks = (1..totalTracks).map { idx ->
            Track(
                id = "t-$idx",
                title = "虚构歌曲 $idx",
                artist = "虚构歌手",
                artistId = "art-1",
                album = "虚构专辑",
                albumId = "alb-1",
                durationMs = 180_000L,
                qualityLabel = "FLAC",
                artwork = ArtworkPalette(Color(0xFF111111), Color(0xFF222222), Color(0xFF333333)),
            )
        }
        // 模拟 publishMirror 只放前 60 首到内存快照，trackCount 为完整总数
        val snapshot = LibrarySnapshot(
            tracks = allTracks.take(60),
            trackCount = totalTracks,
            catalogRevision = 1,
        )
        var fetchCalls = 0
        val fetcher: (JSONObject?, Int) -> NetworkRepository.CatalogPage<Track> = { after, size ->
            fetchCalls += 1
            val offset = after?.optInt("offset", 0) ?: 0
            val slice = allTracks.subList(offset, (offset + size).coerceAtMost(totalTracks))
            val nextOffset = offset + slice.size
            val next = if (nextOffset < totalTracks) JSONObject().put("offset", nextOffset) else null
            NetworkRepository.CatalogPage(rows = slice, next = next, reset = false)
        }

        val state = AllSongsState(pageSize = 50)
        // 假设之前在线选了按名称排序，断网后加载应回退到最近收录，标记名称排序不可用，且能完整翻到第 5 页
        state.sortBy("name")
        state.load(app = null, mirror = null, library = snapshot, live = false, fetchMirrorPage = fetcher)

        assertFalse(state.nameSortAvailable)
        assertEquals("added", state.sort)
        assertEquals(totalTracks, state.total)
        assertEquals(5, state.pages)
        assertEquals(50, state.items.size)
        assertEquals("t-1", state.items.first().id)

        // 断网下再次点击按名称排序应被忽略
        val reqBefore = state.request
        state.sortBy("name")
        assertEquals("added", state.sort)
        assertEquals(reqBefore, state.request)

        // 翻到最后一页（超过 60 首预览，验证不截断、逐页游标直达）
        state.go(5)
        state.load(app = null, mirror = null, library = snapshot, live = false, fetchMirrorPage = fetcher)
        assertEquals(5, state.page)
        assertEquals(30, state.items.size)
        assertEquals("t-201", state.items.first().id)
        assertEquals("t-230", state.items.last().id)
        assertTrue(fetchCalls > 1)
    }

    @Test
    fun offlineMirrorWalkRecoversAfterCursorReset() = runBlocking {
        val allTracks = (1..120).map { idx ->
            Track(
                id = "r-$idx",
                title = "曲目 $idx",
                artist = "歌手",
                artistId = "a",
                album = "专辑",
                albumId = "b",
                durationMs = 120_000L,
                qualityLabel = "MP3",
                artwork = ArtworkPalette(Color(0xFF111111), Color(0xFF222222), Color(0xFF333333)),
            )
        }
        val snapshot = LibrarySnapshot(tracks = allTracks.take(60), trackCount = 120, catalogRevision = 2)
        var injectedReset = false
        val fetcher: (JSONObject?, Int) -> NetworkRepository.CatalogPage<Track> = { after, size ->
            if (!injectedReset && after != null) {
                injectedReset = true
                NetworkRepository.CatalogPage(rows = emptyList(), next = null, reset = true)
            } else {
                val offset = after?.optInt("offset", 0) ?: 0
                val slice = allTracks.subList(offset, (offset + size).coerceAtMost(allTracks.size))
                val nextOffset = offset + slice.size
                val next = if (nextOffset < allTracks.size) JSONObject().put("offset", nextOffset) else null
                NetworkRepository.CatalogPage(rows = slice, next = next, reset = false)
            }
        }

        val state = AllSongsState(pageSize = 50)
        state.load(app = null, mirror = null, library = snapshot, live = false, fetchMirrorPage = fetcher)
        state.go(3)
        state.load(app = null, mirror = null, library = snapshot, live = false, fetchMirrorPage = fetcher)
        assertTrue(injectedReset)
        assertEquals(3, state.page)
        assertEquals(20, state.items.size)
        assertEquals("r-101", state.items.first().id)
    }
}
