package com.trackferry.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.trackferry.nativeapp.design.DesignTokens
import com.trackferry.nativeapp.design.LiquidGlassSurface
import com.trackferry.nativeapp.design.LocalPalette
import com.trackferry.nativeapp.model.OutputKind
import com.trackferry.nativeapp.model.OutputTarget
import com.trackferry.nativeapp.model.PlaybackNotice
import com.trackferry.nativeapp.model.PlaybackSnapshot
import com.trackferry.nativeapp.network.LiveSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal fun PlaybackSnapshot.canSkipFromBar() = outputTargetId != "local" || queue.size >= 2

/** 正在放的能不能搬去别的设备，同网页 `SwitchOutput.tsx` 的 useMovable：暂停也能搬，缓冲和没有歌时不能。 */
internal fun PlaybackSnapshot.canMoveFrom(output: OutputTarget, live: LiveSnapshot, sandbox: Boolean): Boolean {
    if (currentTrack == null || isBuffering) return false
    if (sandbox) return true
    return when (output.kind) {
        OutputKind.Local -> true
        OutputKind.Tv, OutputKind.Cast -> output.isOnline && remotePhase != "buffering" && remotePhase != "idle"
        OutputKind.XiaoAi -> live.onSpeaker(output.id)?.let {
            (it.trackId > 0L || it.onlineKey.isNotBlank()) && (it.phase == "paused" || it.phase == "playing" && it.ours)
        } == true
    }
}

/** 不能拖的原因，同网页 `Home.tsx` 传给 Progress 的：能拖时缓冲中也能拖。本机没就绪前先当能拖，电视没报就当不能。 */
internal fun seekBlockReason(kind: OutputKind, waiting: Boolean, duration: Long, seekable: Boolean?): String? {
    val tv = kind == OutputKind.Tv || kind == OutputKind.Cast
    return when {
        duration > 0L && (seekable ?: (kind == OutputKind.Local)) -> null
        tv -> if (waiting) "电视正在缓冲，稍候即可拖动" else "电视当前暂不支持拖动进度"
        kind == OutputKind.XiaoAi -> "这首歌在音箱上暂不支持拖动进度"
        waiting && seekable != false -> "正在缓冲，稍候即可拖动"
        else -> "当前音频流不支持拖动进度"
    }
}

internal inline fun <T> playbackResult(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}

@Composable
internal fun PlaybackSpinner() {
    CircularProgressIndicator(
        modifier = Modifier.size(DesignTokens.Layout.controlSecondaryIconDp),
        strokeWidth = DesignTokens.Layout.space2xsDp,
        color = LocalPalette.current.stone,
    )
}

@Composable
internal fun BottomNotice(notice: PlaybackNotice, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    LaunchedEffect(notice) {
        delay(notice.durationMs)
        onDismiss()
    }
    LiquidGlassSurface(
        shape = RoundedCornerShape(DesignTokens.Layout.chipRadiusDp),
        fillOverride = palette.sheetSolid.copy(alpha = 0.96f),
        modifier = modifier.padding(DesignTokens.Layout.dockBottomMarginDp)
            .widthIn(max = DesignTokens.Layout.updateGateMaxWidthDp)
            .clickable(onClick = onDismiss),
    ) {
        Row(
            Modifier.padding(horizontal = DesignTokens.Layout.gutterDp, vertical = DesignTokens.Layout.dockBottomMarginDp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceLgDp),
        ) {
            // 同网页 .play-state：字用正文色，左边一个带淡圈的小点说成没成。
            val dot = if (notice.failed) palette.bad else palette.ok
            Box(Modifier.size(DesignTokens.Layout.spaceMdDp).drawBehind {
                drawCircle(dot.copy(alpha = if (notice.failed) 0.18f else 0.16f), radius = size.minDimension)
                drawCircle(dot)
            })
            Text(
                text = notice.text,
                color = palette.ink,
                fontSize = DesignTokens.TypeSize.caption,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .semantics { liveRegion = if (notice.failed) LiveRegionMode.Assertive else LiveRegionMode.Polite },
            )
            notice.action?.let { action ->
                Text(
                    text = action.label, color = palette.stone, fontSize = DesignTokens.TypeSize.body,
                    modifier = Modifier.clickable { onDismiss(); action.run() }.padding(DesignTokens.Layout.spaceMdDp),
                )
            }
        }
    }
}
