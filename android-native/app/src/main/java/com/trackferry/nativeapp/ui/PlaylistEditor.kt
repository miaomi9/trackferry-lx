package com.trackferry.nativeapp.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.trackferry.nativeapp.design.DesignTokens.Layout as L
import com.trackferry.nativeapp.design.DesignTokens.TypeSize as T
import com.trackferry.nativeapp.design.LocalPalette
import com.trackferry.nativeapp.design.spec
import com.trackferry.nativeapp.model.Playlist
import kotlinx.coroutines.launch
import org.json.JSONObject

internal enum class PlaylistEdit(val title: String, val confirm: String) {
    Rename("重命名歌单", "保存名称"), Delete("删除歌单", "确认删除"), Managers("歌单管理者", "保存管理者"),
}

/** 旧服务端不返回 managers，不能把没读到的授权当作全家可改。 */
internal fun playlistManagerIds(root: JSONObject): Set<Long>? {
    if (!root.has("managers")) return null
    if (root.isNull("managers")) return emptySet()
    val managers = root.optJSONArray("managers") ?: return null
    val ids = mutableSetOf<Long>()
    for (i in 0 until managers.length()) {
        val id = managers.optJSONObject(i)?.optLong("id") ?: return null
        if (id <= 0) return null
        ids += id
    }
    return ids
}

internal fun playlistMembers(root: JSONObject): List<Pair<Long, String>> {
    val users = root.optJSONArray("users") ?: error("未能读取家庭成员")
    return buildList {
        for (index in 0 until users.length()) {
            val user = users.getJSONObject(index)
            if (user.optString("role") != "member" || user.optBoolean("disabled")) continue
            add(user.getLong("id") to "${user.optString("display_name")}（${user.optString("username")}）")
        }
    }
}

@Composable
internal fun PlaylistEditDialog(
    mode: PlaylistEdit, playlist: Playlist, managerIds: Set<Long>, onClose: () -> Unit,
    onSubmit: suspend (String, Set<Long>) -> Unit,
) {
    val palette = LocalPalette.current
    val session = LocalListSession.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(playlist.name) }
    var picked by remember { mutableStateOf(managerIds) }
    var members by remember { mutableStateOf<List<Pair<Long, String>>?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val valid = when (mode) {
        PlaylistEdit.Rename -> name.isNotBlank() && name.length <= 40
        PlaylistEdit.Managers -> members != null
        PlaylistEdit.Delete -> true
    }
    LaunchedEffect(mode, session) {
        if (mode == PlaylistEdit.Managers && session != null) {
            playbackResult { playlistMembers(session.request("GET", "/api/users")) }
                .onSuccess { members = it }.onFailure { error = it.message ?: "未能读取家庭成员" }
        }
    }
    UpdateDialog(mode.title, onDismiss = { if (!saving) onClose() }) {
        when (mode) {
            PlaylistEdit.Delete -> Text(
                if (playlist.isLocal) "删除「${playlist.name}」？里面的歌曲会留在曲库和收藏中。"
                else "在${playlist.fromLabel.ifBlank { "曲库服务器" }}上删除「${playlist.name}」？那边的 App 里也会一起消失，里面的歌曲会留在曲库和收藏中。",
                color = palette.ink2, fontSize = T.body,
            )
            PlaylistEdit.Rename -> OutlinedTextField(
                value = name, onValueChange = { if (it.length <= 40) { name = it; error = null } },
                label = { Text("歌单名称") }, enabled = !saving, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = palette.stone, unfocusedBorderColor = palette.line,
                    focusedTextColor = palette.inkBright, unfocusedTextColor = palette.inkBright, cursorColor = palette.stone),
                modifier = Modifier.fillMaxWidth().spec("lists.rename"),
            )
            PlaylistEdit.Managers -> {
                Text("勾选可以删歌、改名、删歌单的家庭成员；不勾选任何成员时所有人都能删改。" +
                    if (playlist.isLocal) "" else "注意：该歌单存在曲库服务器上，在对方 App 中直接删歌、删歌单无法拦截。",
                    color = palette.ink2, fontSize = T.caption)
                val loaded = members
                when {
                    loaded == null -> if (error == null) PlaybackSpinner()
                    loaded.isEmpty() -> Text("还没有家庭成员，请先在「设置 → 家庭成员」添加。", color = palette.ink2, fontSize = T.caption)
                    else -> Column {
                        loaded.forEach { (id, label) ->
                            val checked = id in picked
                            Row(Modifier.fillMaxWidth().heightIn(min = L.chipHeightDp).spec("lists.manager")
                                .toggleable(checked, enabled = !saving, role = Role.Checkbox) { selected ->
                                    picked = if (selected) picked + id else picked - id
                                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(L.spaceMdDp)) {
                                Checkbox(checked, onCheckedChange = null, enabled = !saving,
                                    colors = CheckboxDefaults.colors(checkedColor = palette.stone, checkmarkColor = palette.inkOnStone, uncheckedColor = palette.ink3))
                                Text(label, color = palette.ink, fontSize = T.body)
                            }
                        }
                    }
                }
            }
        }
        error?.let { Text(it, color = palette.bad, fontSize = T.caption) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(L.spaceMdDp, Alignment.End)) {
            PwaButton("取消", kind = PwaBtnKind.Quiet, small = true, enabled = !saving, onClick = onClose)
            PwaButton(if (saving) "正在处理" else mode.confirm, enabled = valid && !saving, small = true,
                kind = if (mode == PlaylistEdit.Delete) PwaBtnKind.Danger else PwaBtnKind.Primary,
                onClick = {
                    if (saving || !valid) return@PwaButton
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            playbackResult { session?.checkCurrent(); onSubmit(name.trim(), picked) }
                                .onSuccess { onClose() }
                                .onFailure { error = it.message ?: "歌单修改失败" }
                        } finally { saving = false }
                    }
                })
        }
    }
}
