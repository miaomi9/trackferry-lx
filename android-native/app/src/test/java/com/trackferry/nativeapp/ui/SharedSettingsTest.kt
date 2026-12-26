package com.trackferry.nativeapp.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import com.trackferry.nativeapp.TrackFerryApp
import com.trackferry.nativeapp.design.LocalGlassBlurEnabled
import com.trackferry.nativeapp.design.LocalHazeState
import com.trackferry.nativeapp.design.ThemePreset
import com.trackferry.nativeapp.design.TrackFerryTheme
import com.trackferry.nativeapp.model.*
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xxhdpi")
class SharedSettingsTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<TrackFerryApp>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    private val folderRead = java.util.concurrent.CountDownLatch(1)
    private val trackRequests = java.util.concurrent.atomic.AtomicInteger()
    private val submitted = java.util.concurrent.atomic.AtomicReference<String>()

    private fun login(admin: Boolean) {
        val role = if (admin) "admin" else "member"
        server.createContext("/") { exchange ->
            var code = 200
            val json = when (exchange.requestURI.path) {
                "/api/library/tracks" -> {
                    check(exchange.requestURI.query.contains("sort=name"))
                    if (trackRequests.incrementAndGet() == 1) code = 503
                    """{"items":[{"id":"7","title":"曲目"}],"total":5001,"pages":251}"""
                }
                "/api/cast/scan" -> {
                    code = 503
                    """{"message":"scan failed"}"""
                }
                "/api/cast" -> """{"error":"poll ok","devices":[]}"""
                "/api/client/v1/me" -> """{"user":{"id":2,"name":"test","role":"$role"},"can":{"settings":$admin}}"""
                "/api/lists/mirror" -> """{"can_manage":false,"items":[]}"""
                "/api/client/v1/mv/folders" -> if (exchange.requestMethod == "PUT") {
                    submitted.set(exchange.requestBody.bufferedReader().readText())
                    """{"folders":[{"dir":"/new"}]}"""
                } else {
                    folderRead.await(10, java.util.concurrent.TimeUnit.SECONDS)
                    """{"folders":[{"dir":"/old"},{"dir":"/new"}]}"""
                }
                "/api/devices" -> """{"devices":[{"device_id":"speaker","name":"测试音箱"}]}"""
                else -> "{}"
            }.toByteArray()
            exchange.sendResponseHeaders(code, json.size.toLong())
            exchange.responseBody.use { it.write(json) }
        }
        server.start()
        app.updateServerConfig(ServerConfig(lanUrl = "http://127.0.0.1:" + server.address.port, serverId = "fake", deviceToken = "test"))
        app.refreshCurrentMe()
        rule.waitUntil(10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            app.currentMe.value.role == role && app.currentMe.value.userId == 2L
        }
    }

    @After fun close() {
        folderRead.countDown()
        server.stop(0)
    }

    @Test fun reopeningFoldersRequiresCurrentGetBeforeReplacingList() {
        login(true)
        val cached = mvFolders(org.json.JSONObject("""{"folders":[{"dir":"/old"}]}"""))
        app.mv.trackFolderScan(com.trackferry.nativeapp.player.MvController.MvFolderSnapshot(false, 0, cached)) { error("idle") }
        val state = MvFoldersState()
        rule.setContent {
            TrackFerryTheme(preset = ThemePreset.Night) {
                CompositionLocalProvider(LocalHazeState provides null, LocalGlassBlurEnabled provides false) {
                    MvFoldersCard(app, state, true, {})
                }
            }
        }
        rule.onNodeWithText("添加文件夹").assertIsNotEnabled()
        rule.onNodeWithText("移除").assertIsNotEnabled()
        folderRead.countDown()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("移除").fetchSemanticsNodes().size == 2 }
        rule.onNodeWithText("添加文件夹").assertIsEnabled()
        rule.onAllNodesWithText("移除")[0].performClick()
        rule.waitUntil(10_000) { submitted.get() != null }
        val dirs = org.json.JSONObject(submitted.get()).getJSONArray("folders")
        org.junit.Assert.assertEquals(1, dirs.length())
        org.junit.Assert.assertEquals("/new", dirs.getString(0))
    }

    @Test fun adminCanStopReadOnlyMirror() {
        login(true)
        rule.setContent {
            TrackFerryTheme(preset = ThemePreset.Night) {
                CompositionLocalProvider(LocalHazeState provides null, LocalGlassBlurEnabled provides false) {
                    NeteasePlaylistDetailScreen(
                        NeteasePlaylist("mirror", "副本", 0, artwork = ArtworkPalette(Color.Red, Color.Blue, Color.Gray)),
                        null, OutputTarget("local", "本机", "", OutputKind.Local), {}, {}, { _, _ -> },
                        { Result.success(Unit) }, { Result.success(Unit) }, {},
                    )
                }
            }
        }
        rule.onNodeWithText("现在刷新").assertExists()
        rule.onNodeWithText("不再同步").performClick()
        rule.onNodeWithText("取消").assertExists()
    }

    @Test fun membersOnlySeeLocalQualityChoices() {
        login(false)
        val config = app.serverConfig.value
        rule.setContent {
            TrackFerryTheme(preset = ThemePreset.Night) {
                CompositionLocalProvider(LocalHazeState provides null, LocalGlassBlurEnabled provides false) {
                    SettingsSubPage(PerformanceTier.Low, config, RouteStatus(), emptyList(),
                        SandboxSimulationState(), 0, {}, {}, {}, {}, {}, {}, {}, startGroup = "play", onBack = {})
                }
            }
        }
        rule.onNodeWithText("音质").performClick()
        rule.onNodeWithText("320k").assertExists()
        for (text in listOf("投屏", "测试音箱", "在线音源", "音乐服务器", "还没加服务器")) {
            rule.onNodeWithText(text).assertDoesNotExist()
        }
    }

    @Test fun onlineRetryReallyRequestsTheSameSort() {
        login(false)
        val state = AllSongsState()
        state.sortBy("name")
        rule.setContent {
            androidx.compose.runtime.LaunchedEffect(state.request) {
                state.load(app, null, LibrarySnapshot(trackCount = 5001), true)
            }
        }
        rule.waitUntil(10_000) { rule.waitForIdle(); state.error != null }
        org.junit.Assert.assertEquals(1, trackRequests.get())
        rule.runOnIdle { state.sortBy("name") }
        rule.waitUntil(10_000) { rule.waitForIdle(); state.loaded }
        org.junit.Assert.assertEquals(2, trackRequests.get())
        org.junit.Assert.assertEquals("曲目", state.items.single().title)
    }

    @Test fun manualScanFailureSurvivesSuccessfulPoll() {
        login(true)
        val active = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            TrackFerryTheme(preset = ThemePreset.Night) {
                CompositionLocalProvider(LocalTabActive provides active.value, LocalHazeState provides null, LocalGlassBlurEnabled provides false) {
                    TVSubPage {}
                }
            }
        }
        rule.onNodeWithText("重新搜索").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("scan failed").fetchSemanticsNodes().isNotEmpty() }
        active.value = true
        rule.waitUntil(10_000) { rule.onAllNodesWithText("poll ok").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("scan failed").assertExists()
    }
}
