package com.trackferry.nativeapp.player

import android.app.Application
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.trackferry.nativeapp.data.NetworkRepository
import com.trackferry.nativeapp.data.SandboxAudioGenerator
import com.trackferry.nativeapp.model.ClientMeInfo
import com.trackferry.nativeapp.model.PlayMode
import com.trackferry.nativeapp.model.ServerConfig
import com.trackferry.nativeapp.network.ClientApiService
import com.trackferry.nativeapp.network.RouteSelector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalHandoffTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val me = ClientMeInfo(serverId = "demo")
    private val base = "http://127.0.0.1:1"
    private val api = ClientApiService(OkHttpClient.Builder().addInterceptor { chain ->
        val body = when (chain.request().url.pathSegments.last()) {
            "outputs" -> """{"tvs":[{"id":"tv","online":true}]}"""
            "snapshot" -> """{"playback":{"count":1,"index":0,"position_ms":81000,"phase":"playing",
                "mode":"loop","playlist_id":"tv-list","revision":"r"},"items":[{"id":99,"duration_ms":180000}]}"""
            else -> """{"confirmed":true}"""
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody()).build()
    }.build())
    // 不启动后台实时流，电视快照和命令全部在本地应答。
    private val repository = NetworkRepository(context, api, RouteSelector(api),
        { ServerConfig(lanUrl = base, deviceToken = "demo") }, scope = CoroutineScope(Job().apply { cancel() }))

    private fun controller() = PlaybackController(context, PlaybackStore(), AudioDspController(), repository,
        SandboxAudioGenerator(context.cacheDir))

    @Test
    fun viewingAnotherDevicePreservesThePausedPhoneWithoutAPlayer() {
        val phone = controller()
        val store = phone.store
        store.setQueue(listOf(FakeMvHost.track("11"), FakeMvHost.track("12")), 1, false)
        store.setPlayMode(PlayMode.Shuffle)
        phone.restorePlaylist("phone-list")
        store.advanceClock(23_000) // 只走了播放时钟，界面快照里的位置还在 0
        for (forced in listOf(false, true)) {
            phone.selectOutputForControl("tv")
            store.setQueue(listOf(FakeMvHost.track("99")))
            store.setPlayMode(PlayMode.Loop)
            store.reconcileClock(81_000)
            phone.restorePlaylist("tv-list")
            if (forced) phone.forceLocalExperience() else phone.selectOutputForControl("local")
            assertEquals("12", store.state.value.currentTrack?.id)
            assertEquals(PlayMode.Shuffle, store.state.value.playMode)
            assertEquals(23_000L, store.currentPositionMs())
            assertEquals("phone-list", phone.playlist)
            assertEquals(false, store.state.value.isPlaying)
        }
        phone.release()
    }

    @Test fun failedStartKeepsLocalSessionAfterRestart() = handoff(clear = false, starts = false)
    @Test fun failedStartKeepsClearedSessionEmptyAfterRestart() = handoff(clear = true, starts = false)
    @Test fun confirmedStartSavesTheIncomingPlaylist() = handoff(clear = false, starts = true)

    private fun handoff(clear: Boolean, starts: Boolean) = runBlocking {
        repository.refreshOutputs().getOrThrow()
        val phone = controller()
        val store = phone.store
        phone.restorePlaylist("phone-list")
        store.setQueue(listOf(FakeMvHost.track("11"), FakeMvHost.track("12")), 1, false)
        store.setPlayMode(PlayMode.RepeatOne)
        store.reconcileClock(23_000)
        phone.listening.bind(me, base) { true }
        phone.selectOutputForControl("tv")
        if (clear) phone.forgetLocalQueue()
        var tried = false
        phone.attachExternalPlayer(object : ExoPlayer by ExoPlayer.Builder(context).build() {
            override fun prepare() = Unit
            override fun play() {
                tried = true
                phone.listening.save(periodic = true)
                phone.setForeground(false)
            }
            override fun getPlayWhenReady() = starts
            override fun isPlaying() = starts
        })
        val result = phone.switchOutputTo("local")
        assertTrue(tried)
        assertEquals(starts, result.isSuccess)
        assertEquals(if (starts) "local" else "tv", store.state.value.outputTargetId)
        // 同一写盘队列再写一个独立账号，读到它时前面的保存、清空都已完成。
        phone.listening.detach()
        store.clearQueue()
        store.setQueue(listOf(FakeMvHost.track("88")), autoPlay = false)
        phone.listening.bind(me.copy(userId = 2), base) { true }
        val marker = ListeningArchive(context.filesDir, me.serverId, 2)
        withTimeout(5_000) { while (marker.read(base).queue.isEmpty()) delay(10) }
        phone.listening.detach()
        phone.release()

        val reopened = controller()
        reopened.listening.bind(me, base) { true }
        val restored = reopened.store.state.value
        when {
            starts -> {
                assertEquals("99", restored.currentTrack?.id)
                assertEquals(PlayMode.Loop, restored.playMode)
                assertTrue(restored.positionMs in 81_000L..82_000L)
                assertEquals("tv-list", reopened.playlist)
            }
            clear -> assertTrue(restored.queue.isEmpty())
            else -> {
                assertEquals(listOf("11", "12"), restored.queue.map { it.id })
                assertEquals(1, restored.currentIndex)
                assertEquals(23_000L, reopened.store.currentPositionMs())
                assertEquals(PlayMode.RepeatOne, restored.playMode)
                assertEquals("phone-list", reopened.playlist)
            }
        }
        reopened.release()
    }
}
