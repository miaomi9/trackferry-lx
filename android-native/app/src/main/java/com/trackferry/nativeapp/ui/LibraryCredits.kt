package com.trackferry.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.trackferry.nativeapp.core.ArtistNameMatcher
import com.trackferry.nativeapp.design.DesignTokens.Layout as L
import com.trackferry.nativeapp.design.DesignTokens.TypeSize as T
import com.trackferry.nativeapp.design.LocalPalette
import com.trackferry.nativeapp.model.Track

private val unknownCredit = Regex("""downloads?|unknown( artist)?|music|track\s*\d*|未知(歌手|艺术家|艺人)?|佚名|下载""", RegexOption.IGNORE_CASE)

internal fun artistCredits(raw: String, besides: String = ""): Pair<Boolean, List<String>> {
    val credited = ArtistNameMatcher.splitArtistNames(raw).filterNot(unknownCredit::matches).distinctBy { it.lowercase() }
    val own = ArtistNameMatcher.splitArtistNames(besides)
    val visible = credited.filterNot { name -> own.any { it.equals(name, true) } }
    return (credited.size != visible.size) to visible
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryCredits(
    artist: String,
    track: Track? = null,
    besides: String = "",
    showAlbum: Boolean = false,
    interactive: Boolean = true,
    extra: String = "",
    search: (() -> Unit)? = null,
) {
    val (along, names) = remember(artist, besides) { artistCredits(artist, besides) }
    val open = LocalLibraryOpen.current.takeIf { interactive }
    val color = LocalPalette.current.ink2
    val size = if (track == null) T.body else T.caption
    @Composable fun part(label: String, target: LibraryRoute? = null) {
        val link = if (open == null || target == null) Modifier else Modifier
            .clickable(role = Role.Button) { if (search != null) search() else open(target) }
            .widthIn(min = L.chipHeightDp).heightIn(min = L.chipHeightDp)
        Box(link, contentAlignment = Alignment.CenterStart) {
            Text(label, color = color, fontSize = size, maxLines = if (target == null) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(L.spaceXsDp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (along && names.isNotEmpty()) part("和")
        if (names.isEmpty() && besides.isBlank()) part("没有歌手信息")
        names.forEachIndexed { i, name ->
            if (i > 0) part("/")
            part(name, LibraryRoute.ArtistDetail("art-${kotlin.math.abs(name.hashCode())}", name = name))
        }
        if (showAlbum && track != null && track.album.isNotBlank()) {
            if (names.isNotEmpty() || besides.isBlank()) part("·")
            // 缺少 album_id 时解析器生成的占位编号不能用于查专辑。
            val id = track.albumId.takeUnless { it.isBlank() || it == "alb-${kotlin.math.abs((track.album + track.artist).hashCode())}" }
            part(track.album, id?.let { LibraryRoute.AlbumDetail(it) })
        }
        if (extra.isNotBlank()) part("· $extra")
    }
}
