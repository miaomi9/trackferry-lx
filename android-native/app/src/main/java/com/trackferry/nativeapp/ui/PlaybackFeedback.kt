package com.trackferry.nativeapp.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.trackferry.nativeapp.design.DesignTokens
import com.trackferry.nativeapp.design.LiquidGlassSurface
import com.trackferry.nativeapp.design.LocalPalette
import com.trackferry.nativeapp.model.OutputKind
import com.trackferry.nativeapp.model.PlaybackNotice
import com.trackferry.nativeapp.model.PlaybackSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal fun PlaybackSnapshot.canSkipFromBar() = outputTargetId != "local" || queue.size >= 2

internal fun seekBlockReason(kind: OutputKind, waiting: Boolean, duration: Long, seekable: Boolean?): String? {
    val tv = kind == OutputKind.Tv || kind == OutputKind.Cast
    return when {
        waiting -> if (tv) "电视正在缓冲，稍候即可拖动" else "正在缓冲，稍候即可拖动"
        seekable != false && duration > 0L -> null
        tv -> "电视当前暂不支持拖动进度"
        kind == OutputKind.XiaoAi -> "这首歌在音箱上暂不支持拖动进度"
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
        ) {
            Text(
                text = notice.text,
                color = if (notice.failed) palette.bad else palette.ok,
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
