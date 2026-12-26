package com.trackferry.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.trackferry.nativeapp.TrackFerryApp
import com.trackferry.nativeapp.data.NetworkRepository
import com.trackferry.nativeapp.design.DesignTokens.Layout as L
import com.trackferry.nativeapp.design.DesignTokens.TypeSize as T
import com.trackferry.nativeapp.design.LocalPalette
import com.trackferry.nativeapp.design.spec
import com.trackferry.nativeapp.model.Track
import com.trackferry.nativeapp.network.WriteResults
import kotlinx.coroutines.launch

internal val LocalListSession = staticCompositionLocalOf<NetworkRepository.ListSession?> { null }

@Composable
internal fun WriteResultsPanel(results: WriteResults, busy: Boolean, error: String?, onRetry: (List<String>) -> Unit) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(L.spaceMdDp)) {
        results.targets.forEach { target ->
            Column(
                Modifier.fillMaxWidth().spec("lists.result", radius = L.spaceXlDp)
                    .background(palette.ink.copy(alpha = 0.07f), RoundedCornerShape(L.spaceXlDp))
                    .padding(horizontal = L.spaceXlDp, vertical = L.spaceLgDp),
                verticalArrangement = Arrangement.spacedBy(L.spaceXsDp),
            ) {
                Text(target.name, color = palette.ink, fontSize = T.body, fontWeight = FontWeight.SemiBold)
                Text(target.detail, color = if (target.status == "failed") palette.bad else palette.ink2, fontSize = T.caption)
            }
        }
        if (error != null) Text(error, color = palette.bad, fontSize = T.caption)
        if (results.failedIds.isNotEmpty()) PwaButton(text = "重试失败的位置", small = true, enabled = !busy,
            onClick = { onRetry(results.failedIds) })
    }
}

@Composable
internal fun rememberFavoriteAction(app: TrackFerryApp, session: NetworkRepository.ListSession): (Track) -> Unit {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var song by remember { mutableStateOf<Track?>(null) }
    var choices by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var report by remember { mutableStateOf<WriteResults?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit(track: Track, ids: List<String>? = null) {
        if (busy || !session.current() || track.sourceKey == "missing") return
        if (app.serverConfig.value.isSandboxMode) {
            app.playbackStore.setFavorite(track.id, !track.isFavorite)
            app.repository.setFavorite(track, !track.isFavorite)
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                playbackResult {
                    if (track.isFavorite && ids == null) {
                        val state = session.favoriteState(track)
                        if (state.needsChoice) {
                            choices = state.locations
                            song = track
                            return@launch
                        }
                    }
                    session.writeFavorite(track, !track.isFavorite, ids.orEmpty())
                }.onSuccess { result ->
                    if (!session.current()) return@launch
                    choices = emptyList()
                    report = result.takeIf { it.incomplete }
                    song = track.takeIf { report != null }
                }.onFailure {
                    if (!session.current()) return@launch
                    val message = it.message ?: "收藏未确认，请刷新"
                    if (song == null) app.playbackStore.setErrorMessage(message) else error = message
                }
            } finally { busy = false }
        }
    }

    song?.let { track ->
        val results = report
        val palette = LocalPalette.current
        val title = if (results == null) "从哪里移除收藏" else if (track.isFavorite) "取消收藏结果" else "收藏结果"
        UpdateDialog(title, onDismiss = {
            if (!busy) { song = null; choices = emptyList(); report = null; error = null }
        }) {
            if (results == null) {
                Text("《${track.title}》", color = palette.ink2, fontSize = T.caption)
                Column {
                    SheetOptionRow(onClick = if (busy) null else ({ submit(track, emptyList()) })) {
                        Text("从所有收藏位置移除", color = palette.ink, fontSize = T.body)
                    }
                    choices.forEach { (id, name) ->
                        SheetOptionRow(onClick = if (busy) null else ({ submit(track, listOf(id)) })) {
                            Text(name, color = palette.ink, fontSize = T.body)
                        }
                    }
                }
                error?.let { Text(it, color = palette.bad, fontSize = T.caption) }
            } else WriteResultsPanel(results, busy, error) { submit(track, it) }
        }
    }
    return remember { { track -> submit(track) } }
}

internal fun WriteResults.addSummary(name: String, title: String, batchSize: Int?): String {
    val changed = targets.count { it.status == "changed" }
    val queued = targets.count { it.status == "queued" }
    if (batchSize == null) return when {
        queued > 0 && changed > 0 -> "已加入本地歌单，正在转存，入库后同步到「$name」"
        queued > 0 -> "正在转存《$title》到曲库，入库后自动加入「$name」"
        changed > 0 -> "已加入${if (targets.size > 1) "${targets.size} 张" else ""}「$name」歌单"
        else -> "「$name」里已经有这首歌"
    }
    targets.singleOrNull()?.let { t ->
        return when {
            t.queued > 0 && t.added > 0 -> "已加入「$name」：新增 ${t.added} 首，${t.queued} 首正在转存"
            t.queued > 0 -> "正在转存 ${t.queued} 首歌曲，入库后自动加入「$name」"
            t.added > 0 && t.unchanged > 0 -> "已加入「$name」：新增 ${t.added} 首，${t.unchanged} 首已在歌单中"
            t.added > 0 -> "已将 ${t.added} 首歌加入「$name」"
            else -> "「$name」里已经包含所选的 ${t.unchanged.takeIf { it > 0 } ?: batchSize} 首歌"
        }
    }
    return when {
        queued > 0 && changed > 0 -> "已加入本地歌单，部分曲目转存完成后将同步到「$name」"
        queued > 0 -> "正在转存所选歌曲，入库后自动加入「$name」"
        changed > 0 -> "已加入 $changed 张「$name」歌单"
        else -> "所选歌曲均已在「$name」歌单中"
    }
}
