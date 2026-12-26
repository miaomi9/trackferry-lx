package com.trackferry.nativeapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.trackferry.nativeapp.TrackFerryApp
import com.trackferry.nativeapp.design.DesignTokens.Layout as L
import com.trackferry.nativeapp.design.DesignTokens.TypeSize as T
import com.trackferry.nativeapp.design.LocalPalette
import com.trackferry.nativeapp.network.AdminApiHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

internal fun fillHint(fill: JSONObject): String {
    if (!fill.optBoolean("on")) return "关着：缺的封面显示占位图"
    return "到开着的平台上找同一首的封面和歌词" + when {
        fill.optBoolean("running") && fill.has("left") -> "，正在找，还剩 ${fill.optInt("left")} 张专辑"
        fill.optInt("missing") > 0 -> "，还有 ${fill.optInt("missing")} 首没有封面"
        fill.has("missing") -> "，曲库都有封面了"
        else -> ""
    }
}

@Composable
internal fun SourceRate(ok: Int, failed: Int) {
    val total = ok + failed
    if (total <= 0) return
    val p = LocalPalette.current
    Column(Modifier.padding(horizontal = L.spaceMdDp)) {
        Box(Modifier.width(L.nowBarHeightDp).height(L.spaceXsDp).background(p.line)) {
            if (ok > 0) Box(Modifier.fillMaxWidth(ok.toFloat() / total).fillMaxHeight().background(p.ok))
        }
        Text("$ok / $total", color = p.ink2, fontSize = T.micro)
    }
}

@Composable
internal fun LocalQr(text: String, label: String) {
    val grid = remember(text) { playbackResult { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 1, 1) }.getOrNull() }
    if (grid == null) { Text("无法生成二维码", color = LocalPalette.current.bad); return }
    Canvas(Modifier.size(L.playerCoverDp).background(Color.White).semantics { contentDescription = label }) {
        val step = kotlin.math.floor(size.minDimension / grid.width)
        val pad = (size.minDimension - step * grid.width) / 2
        for (y in 0 until grid.height) for (x in 0 until grid.width) if (grid[x, y]) {
            drawRect(Color.Black, Offset(pad + x * step, pad + y * step), Size(step, step))
        }
    }
}

@Composable
internal fun NeteaseLogin(app: TrackFerryApp?, close: () -> Unit, done: (JSONObject) -> Unit) {
    val p = LocalPalette.current
    var paste by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    var url by remember(round, paste) { mutableStateOf("") }
    var state by remember(round, paste) { mutableStateOf("") }
    var error by remember(round, paste) { mutableStateOf<String?>(null) }
    var secret by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val session = LocalListSession.current
    val path = "/api/sources/netease/qr"
    LaunchedEffect(paste, round, session) {
        if (paste) return@LaunchedEffect
        playbackResult {
            url = AdminApiHelper.requestJson(app, "POST", path).getOrThrow().getString("url")
            while (state != "expired") {
                delay(2000)
                val reply = AdminApiHelper.requestJson(app, "GET", path).getOrThrow()
                state = reply.getString("state")
                if (state == "done") { done(reply.getJSONObject("account")); break }
            }
        }.onFailure { error = it.message ?: "获取二维码失败" }
    }
    DisposableEffect(session) { onDispose {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { if (session?.current() == true) playbackResult { session.request("DELETE", path) } }
    } }
    Dialog(onDismissRequest = close) {
        Column(Modifier.background(p.elevated, RoundedCornerShape(L.playerCoverRadiusDp)).verticalScroll(rememberScrollState()).padding(L.gutterDp),
            verticalArrangement = Arrangement.spacedBy(L.spaceXlDp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("登录网易云音乐", color = p.inkBright, fontSize = T.sheetTitle)
            if (paste) {
                Text("电脑浏览器打开 music.163.com 并登录\n按 F12，进“应用程序 → Cookie”\n复制 MUSIC_U 那一行的值，贴到这里", color = p.ink2)
                SubPasswordField(label = "MUSIC_U", value = secret, onValueChange = { secret = it }, enabled = !busy)
                PwaButton(if (busy) "正在核对…" else "登录", enabled = !busy && secret.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        AdminApiHelper.requestJson(app, "POST", "/api/sources/netease/account", JSONObject().put("cookie", secret.trim()))
                            .onSuccess(done).onFailure { error = it.message ?: "登录失败" }
                        busy = false
                    }
                })
            } else {
                if (error != null || state == "expired") PwaButton("换一张", onClick = { round++ })
                else if (url.isNotBlank()) LocalQr(url, "网易云登录二维码") else PlaybackSpinner()
                if (error == null) Text(when {
                    state == "expired" -> "二维码过期了"
                    state == "scanned" -> "扫到了，在手机上点确认"
                    url.isBlank() -> "正在取二维码"
                    else -> "用网易云音乐 App 扫一扫"
                }, color = p.ink)
            }
            error?.let { Text(it, color = p.bad) }
            PwaButton(if (paste) "改用扫码" else "扫码登不上？粘贴凭据", enabled = !busy, onClick = { paste = !paste })
            Text("登录凭据只留在这台机器的 data/private", color = p.ink3, fontSize = T.caption)
            PwaButton("关闭", kind = PwaBtnKind.Quiet, onClick = close)
        }
    }
}
