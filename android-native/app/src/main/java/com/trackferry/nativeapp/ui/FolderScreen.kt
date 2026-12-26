package com.trackferry.nativeapp.ui

import com.trackferry.nativeapp.stage.WaterPicture
import com.trackferry.nativeapp.stage.WaterBackdrop
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trackferry.nativeapp.data.NetworkRepository
import com.trackferry.nativeapp.design.DesignTokens
import com.trackferry.nativeapp.design.GlassBottomSheet
import com.trackferry.nativeapp.design.LiquidGlassSurface
import com.trackferry.nativeapp.design.LocalPalette
import com.trackferry.nativeapp.design.TfIcon
import com.trackferry.nativeapp.design.TfSwitch
import com.trackferry.nativeapp.design.TfVectorIcon
import com.trackferry.nativeapp.design.rememberIosFlingBehavior
import com.trackferry.nativeapp.model.ArtworkPalette
import com.trackferry.nativeapp.model.OutputTarget
import com.trackferry.nativeapp.model.Track
import com.trackferry.nativeapp.network.FolderDetailPayload
import com.trackferry.nativeapp.network.FolderListeningPayload
import com.trackferry.nativeapp.core.ListRules
import com.trackferry.nativeapp.core.grouped
import com.trackferry.nativeapp.network.FolderNodePayload
import com.trackferry.nativeapp.network.FolderTreePayload
import com.trackferry.nativeapp.stage.CoverArtwork
import com.trackferry.nativeapp.stage.formatDuration
import kotlinx.coroutines.launch

private val FolderFallbackArt = ArtworkPalette(DesignTokens.FolderArt.fallbackTop, DesignTokens.FolderArt.fallbackBottom, DesignTokens.FolderArt.fallbackAccent, styleId = 0)

@Composable
internal fun FolderGlyphIcon(
    tint: Color,
    size: Dp = DesignTokens.Layout.folderPanelRadiusDp,
    open: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 20f
        val stroke = Stroke(width = DesignTokens.Layout.folderGlyphStrokeBoldDp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            if (open) {
                moveTo(2.5f * s, 6f * s)
                lineTo(4f * s, 4.5f * s)
                lineTo(7.8f * s, 4.5f * s)
                lineTo(9.5f * s, 6.3f * s)
                lineTo(16.5f * s, 6.3f * s)
                lineTo(16.5f * s, 9f * s)
                moveTo(4.6f * s, 9f * s)
                lineTo(17.8f * s, 9f * s)
                lineTo(16f * s, 15.8f * s)
                lineTo(3.2f * s, 15.8f * s)
                close()
            } else {
                moveTo(2.5f * s, 5.5f * s)
                lineTo(4f * s, 4f * s)
                lineTo(7.8f * s, 4f * s)
                lineTo(9.6f * s, 6f * s)
                lineTo(16.2f * s, 6f * s)
                lineTo(17.5f * s, 7.3f * s)
                lineTo(17.5f * s, 15f * s)
                lineTo(16.2f * s, 16.3f * s)
                lineTo(3.8f * s, 16.3f * s)
                lineTo(2.5f * s, 15f * s)
                close()
            }
        }
        drawPath(p, color = tint, style = stroke)
    }
}

@Composable
private fun FolderSleeveArtwork(
    node: FolderNodePayload,
    pocketRadius: Dp,
    modifier: Modifier = Modifier,
    withSleeve: Boolean = true,
) {
    val palette = LocalPalette.current
    val previews = remember(node.previewCoverUrls) { node.previewCoverUrls.filter { it.isNotBlank() } }
    val isStack = previews.size >= 2
    val showCollage = node.directTracks == 0 && previews.size >= 2
    val hasSingleVinyl = !isStack && !node.coverUrl.isNullOrBlank()

    if (!withSleeve) {
        BoxWithConstraints(
            modifier = modifier
                .aspectRatio(1f)
                .clip(RoundedCornerShape(pocketRadius))
                .background(palette.ink.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            FolderArtContent(
                node = node,
                previews = previews,
                showCollage = showCollage,
                side = maxWidth,
                cornerRadius = pocketRadius,
            )
        }
        return
    }

    BoxWithConstraints(
        modifier = modifier.aspectRatio(100f / 110f),
    ) {
        val w = maxWidth
        val h = maxHeight

        // 形态 A：多图合集 —— 顶部两层真实立体叠层唱片
        if (isStack) {
            val back2 = previews[2 % previews.size]
            val back1 = previews[1]
            val layer2W = w * 0.76f
            val layer1W = w * 0.88f

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(layer2W)
                    .clip(RoundedCornerShape((pocketRadius - DesignTokens.Layout.folderBarDp).coerceAtLeast(DesignTokens.Layout.spaceSmDp)))
                    .alpha(0.68f),
            ) {
                CoverArtwork(artwork = FolderFallbackArt, size = layer2W, cornerRadius = 0.dp, coverUrl = back2, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.24f)))
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = h * 0.045f)
                    .size(layer1W)
                    .clip(RoundedCornerShape((pocketRadius - DesignTokens.Layout.hairlineDp).coerceAtLeast(DesignTokens.Layout.spaceMdDp)))
                    .border(
                        width = DesignTokens.Layout.folderStrokeDp,
                        color = Color.White.copy(alpha = if (palette.isDark) 0.20f else 0.65f),
                        shape = RoundedCornerShape((pocketRadius - DesignTokens.Layout.hairlineDp).coerceAtLeast(DesignTokens.Layout.spaceMdDp)),
                    ),
            ) {
                CoverArtwork(artwork = FolderFallbackArt, size = layer1W, cornerRadius = 0.dp, coverUrl = back1, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.14f)))
            }
        } else if (hasSingleVinyl) {
            // 形态 B：单图目录 —— 丝绸光泽黑胶唱片顶弧微露
            val discSize = w * 0.82f
            val labelTint = palette.stone
            Canvas(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = h * 0.015f)
                    .size(discSize),
            ) {
                val r = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    brush = Brush.sweepGradient(
                        0.00f to DesignTokens.FolderArt.metal0,
                        0.10f to DesignTokens.FolderArt.metal1,
                        0.22f to DesignTokens.FolderArt.metal2,
                        0.38f to DesignTokens.FolderArt.metal3,
                        0.52f to DesignTokens.FolderArt.metal4,
                        0.66f to DesignTokens.FolderArt.metal5,
                        0.84f to DesignTokens.FolderArt.metal6,
                        1.00f to DesignTokens.FolderArt.metal0,
                        center = center,
                    ),
                    radius = r,
                    center = center,
                )
                for (step in 1..6) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.055f),
                        radius = r * (0.44f + step * 0.085f),
                        center = center,
                        style = Stroke(width = DesignTokens.Layout.folderLineThinDp.toPx()),
                    )
                }
                drawCircle(
                    color = labelTint.copy(alpha = 0.85f),
                    radius = r * 0.34f,
                    center = center,
                )
                drawCircle(
                    color = DesignTokens.FolderArt.plate,
                    radius = r * 0.09f,
                    center = center,
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = r - DesignTokens.Layout.folderDividerDp.toPx(),
                    center = center,
                    style = Stroke(width = DesignTokens.Glass.borderWidth.toPx()),
                )
            }
        }

        val pocketShape = RoundedCornerShape(pocketRadius)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(pocketShape)
                .background(palette.ink.copy(alpha = 0.08f))
                .border(
                    width = DesignTokens.Layout.folderStrokeDp,
                    color = Color.White.copy(alpha = if (palette.isDark) 0.18f else 0.65f),
                    shape = pocketShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            FolderArtContent(
                node = node,
                previews = previews,
                showCollage = showCollage,
                side = w,
                cornerRadius = pocketRadius,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (palette.isDark) 0.18f else 0.28f),
                            0.18f to Color.White.copy(alpha = 0.02f),
                            0.40f to Color.Transparent,
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun FluidPlayCircleButton(
    onClick: () -> Unit,
    size: Dp = DesignTokens.Layout.folderGlyphLargeDp,
    darkGlass: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.89f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 560f),
        label = "fluidPlayScale",
    )
    val bgColor = if (darkGlass) DesignTokens.FolderArt.darkGlass else palette.ink.copy(alpha = 0.10f)
    val iconTint = if (darkGlass) Color.White else palette.inkBright
    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(bgColor)
            .border(
                width = DesignTokens.Layout.folderStrokeDp,
                color = Color.White.copy(alpha = if (darkGlass) 0.26f else if (palette.isDark) 0.14f else 0.55f),
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (darkGlass) 0.22f else 0.14f),
                        0.45f to Color.Transparent,
                    ),
                ),
        )
        TfVectorIcon(icon = TfIcon.Play, tint = iconTint, size = size * 0.48f)
    }
}

@Composable
private fun FolderArtContent(
    node: FolderNodePayload,
    previews: List<String>,
    showCollage: Boolean,
    side: Dp,
    cornerRadius: Dp,
) {
    val palette = LocalPalette.current
    if (showCollage) {
        val tiles = List(4) { idx -> previews[idx % previews.size] }
        val gap = DesignTokens.Layout.folderArtGapDp
        val tileSize = (side - gap) / 2
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                CoverArtwork(artwork = FolderFallbackArt, size = tileSize, cornerRadius = 0.dp, coverUrl = tiles[0], modifier = Modifier.weight(1f).fillMaxHeight())
                CoverArtwork(artwork = FolderFallbackArt, size = tileSize, cornerRadius = 0.dp, coverUrl = tiles[1], modifier = Modifier.weight(1f).fillMaxHeight())
            }
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                CoverArtwork(artwork = FolderFallbackArt, size = tileSize, cornerRadius = 0.dp, coverUrl = tiles[2], modifier = Modifier.weight(1f).fillMaxHeight())
                CoverArtwork(artwork = FolderFallbackArt, size = tileSize, cornerRadius = 0.dp, coverUrl = tiles[3], modifier = Modifier.weight(1f).fillMaxHeight())
            }
        }
    } else if (!node.coverUrl.isNullOrBlank()) {
        CoverArtwork(
            artwork = FolderFallbackArt,
            size = side,
            cornerRadius = cornerRadius,
            coverUrl = node.coverUrl,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        FolderGlyphIcon(tint = palette.ink2, size = (side * 0.36f).coerceIn(DesignTokens.Layout.folderPanelRadiusDp, DesignTokens.Layout.folderSearchHeightDp), open = true)
    }
}

private data class FlatFolderTreeRow(
    val node: FolderNodePayload,
    val depth: Int,
    val hasChildren: Boolean,
    val expanded: Boolean,
    val onActivePath: Boolean,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderBrowseScreen(
    repository: NetworkRepository?,
    initialFolderId: String?,
    currentTrackId: String?,
    activeOutput: OutputTarget,
    onOpenOutputSheet: () -> Unit,
    onBack: () -> Unit,
    onPlayFolderQueue: (tracks: List<Track>, startIndex: Int, startFromMs: Long, listId: String?, ordered: Boolean) -> Unit,
    onOpenTrackMenu: (Track) -> Unit,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var activeFolderId by remember(initialFolderId) { mutableStateOf(initialFolderId.orEmpty()) }
    var tree by remember { mutableStateOf<FolderTreePayload?>(null) }
    var detail by remember { mutableStateOf<FolderDetailPayload?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var childSort by remember { mutableStateOf("name") }
    var childGallery by remember { mutableStateOf(true) }
    var trackSort by remember { mutableStateOf("") }
    var trackFilter by remember { mutableStateOf("") }
    var rulesOpen by remember { mutableStateOf(false) }
    var policyBusy by remember { mutableStateOf(false) }
    var policyError by remember { mutableStateOf<String?>(null) }
    var treeSheetOpen by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var detailRevision by remember { mutableIntStateOf(0) }
    val favoriteAction = LocalTrackFerryActions.current?.toggleFavorite
    val favorites = remember(repository, activeFolderId) { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(repository, activeFolderId) {
        repository?.favoriteChanges?.collect { (id, enabled) -> favorites[id] = enabled }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    var playJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val navigateFolder: (String) -> Unit = { nextId ->
        playJob?.cancel()
        if (nextId != activeFolderId) {
            detail = null
            error = null
            loading = true
            policyError = null
            rulesOpen = false
        }
        activeFolderId = nextId
        trackFilter = ""
        trackSort = ""
        treeSheetOpen = false
    }

    // 系统返回键在子目录逐级返回上一级，弹窗开启时先关闭弹窗
    BackHandler(enabled = LocalTabActive.current) {
        when {
            treeSheetOpen -> treeSheetOpen = false
            !detail?.folder?.parentId.isNullOrBlank() -> navigateFolder(detail!!.folder.parentId)
            else -> onBack()
        }
    }

    LaunchedEffect(repository, revision) {
        if (repository == null) {
            loading = false
            error = "当前未连接到曲库服务"
            return@LaunchedEffect
        }
        repository.loadFoldersTree().onSuccess { loaded ->
            tree = loaded
            if (activeFolderId.isBlank() && loaded.rootId.isNotBlank()) {
                activeFolderId = loaded.rootId
            }
            error = null
        }.onFailure { err ->
            error = err.message ?: "无法读取目录树"
            loading = false
        }
    }

    LaunchedEffect(repository, tree, activeFolderId, childSort, trackSort, revision, detailRevision) {
        val t = tree ?: return@LaunchedEffect
        if (!t.enabled || !t.available) {
            loading = false
            return@LaunchedEffect
        }
        val target = activeFolderId.ifBlank { t.rootId.ifBlank { "root" } }
        loading = true
        repository?.loadFolderDetail(target, childSort, trackSort)?.onSuccess { loaded ->
            favorites.clear()
            detail = loaded
            error = null
            loading = false
        }?.onFailure { err ->
            detail = null
            error = err.message ?: "无法加载文件夹内容"
            loading = false
        }
    }

    fun updateListening(patch: (FolderListeningPayload) -> FolderListeningPayload) {
        val current = detail ?: return
        if (policyBusy || loading || repository == null) return
        policyBusy = true
        policyError = null
        scope.launch {
            try {
                val result = repository.setFolderListening(current.listId, patch(current.listening))
                if (detail?.listId != current.listId) return@launch
                result.onSuccess { saved ->
                    detail = detail?.copy(listening = saved, resume = detail?.resume?.takeIf { saved.remember })
                    if (saved.byTitle != current.listening.byTitle || saved.remember && !current.listening.remember) {
                        detailRevision++
                    }
                }.onFailure { policyError = it.message }
            } finally {
                policyBusy = false
            }
        }
    }

    fun playFolder(id: String, recursive: Boolean, resume: com.trackferry.nativeapp.network.FolderResumePayload? = null, restart: Boolean = false) {
        playJob?.cancel()
        val sort = if (id == activeFolderId) trackSort else ""
        playJob = scope.launch {
            val result = repository?.loadFolderDetail(id, sort = sort, recursive = recursive) ?: return@launch
            val queue = result.getOrElse {
                android.widget.Toast.makeText(context, it.message ?: "无法读取播放队列", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (queue.tracks.size > ListRules.MAX_QUEUE) {
                android.widget.Toast.makeText(context, "一次最多播放 20,000 首，请选择子目录或较小的歌单", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            val saved = if (restart) null else resume ?: queue.resume?.takeIf { queue.listening.remember && it.recursive == recursive }
            val index = queue.indexFor(saved)
            if (index !in queue.tracks.indices) {
                android.widget.Toast.makeText(context, "曲目已移走，请刷新文件夹", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            onPlayFolderQueue(queue.tracks, index, saved?.positionMs ?: 0L,
                queue.playbackId.ifBlank { queue.listId }, restart || queue.listening.ordered)
        }
    }

    WaterBackdrop(detail?.folder?.coverUrl?.takeIf { it.isNotBlank() }?.let { WaterPicture.Cover(it, FolderFallbackArt) })
    val crumbs = detail?.breadcrumbs.orEmpty()
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val treeIconOnly = screen.screenWidthDp <= 430
    val backLabel = if (!detail?.folder?.parentId.isNullOrBlank()) {
        crumbs.getOrNull(crumbs.size - 2)?.name?.ifBlank { "上一级" } ?: "上一级"
    } else {
        "曲库"
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = DesignTokens.Layout.gutterDp,
                        end = DesignTokens.Layout.gutterDp,
                        // 和曲库其他子页一样，状态栏下只留 12dp；不再按网页桌面顶栏再空出 76dp
                        top = DesignTokens.Layout.spaceXlDp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                LibraryBackLink(
                    label = backLabel,
                    onClick = {
                        val parent = detail?.folder?.parentId.orEmpty()
                        if (parent.isNotBlank()) navigateFolder(parent) else onBack()
                    },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
                ) {
                    if (tree?.available == true && tree?.enabled == true) {
                        LiquidGlassSurface(
                            shape = RoundedCornerShape(DesignTokens.Layout.folderToolbarRadiusDp),
                            elevation = 0.dp,
                            modifier = Modifier
                                .height(DesignTokens.Layout.folderToolbarHeightDp)
                                .semantics { contentDescription = "目录树" }
                                .clickable(role = Role.Button) { treeSheetOpen = true },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = if (treeIconOnly) DesignTokens.Layout.spaceXlDp else DesignTokens.Layout.folderGlyphSmallDp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceSmDp),
                            ) {
                                FolderGlyphIcon(tint = palette.ink2, size = DesignTokens.Layout.space2xlDp, open = true)
                                // 窄屏只留图标，把位置让给上一级的名字（同网页 430 以下）
                                if (!treeIconOnly) Text(
                                    text = "目录树",
                                    color = palette.inkBright,
                                    fontSize = DesignTokens.TypeSize.caption,
                                    fontWeight = FontWeight(520),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    OutputPillBadge(activeOutput = activeOutput, onClick = onOpenOutputSheet)
                }
            }

            if (crumbs.size > 1) {
                val crumbScroll = rememberScrollState()
                LaunchedEffect(detail?.folder?.id) {
                    crumbScroll.animateScrollTo(crumbScroll.maxValue)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(crumbScroll)
                        .padding(
                            start = DesignTokens.Layout.gutterDp,
                            end = DesignTokens.Layout.gutterDp,
                            top = DesignTokens.Layout.spaceLgDp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.folderBarDp),
                ) {
                    crumbs.forEachIndexed { idx, crumb ->
                        if (idx > 0) {
                            TfVectorIcon(icon = TfIcon.ChevronRight, tint = palette.ink3, size = DesignTokens.Layout.spaceLgDp)
                        }
                        val isLast = idx == crumbs.lastIndex
                        Text(
                            text = crumb.name,
                            color = if (isLast) palette.inkBright else palette.ink2,
                            fontSize = DesignTokens.TypeSize.folderBody,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(DesignTokens.Layout.spaceMdDp))
                                .clickable(enabled = !isLast) { navigateFolder(crumb.id) }
                                .padding(horizontal = DesignTokens.Layout.spaceSmDp, vertical = DesignTokens.Layout.folderChipPadDp),
                        )
                    }
                }
            }

            val currentTree = tree
            if (currentTree != null && !currentTree.enabled) {
                FolderNotice("文件夹视图已在设置中关闭", "管理员可以在「设置 → 曲库 → 文件夹视图」重新开启。")
                return@Column
            }
            if (currentTree != null && !currentTree.available) {
                FolderNotice(
                    "当前曲库还没有可用于构建目录树的路径信息",
                    if (currentTree.missingSources.isNotEmpty()) {
                        "当前来源（${currentTree.missingSources.joinToString("、")}）尚未返回文件路径。如果刚升级服务端，请到设置里手动同步一次曲库；" +
                            "若使用 Jellyfin / Emby 普通账号，部分版本会隐藏文件路径，可改用管理员账号或 API Key 连接。"
                    } else "接入音乐文件夹或音乐服务器并完成同步后，即可按目录树浏览。",
                ) { FolderActionButton(label = "重新检查", primary = false, onClick = { revision++ }) }
                return@Column
            }

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val isWide = maxWidth >= DesignTokens.Layout.folderWideDp
                Row(modifier = Modifier.fillMaxSize()) {
                    if (isWide && currentTree != null) {
                        LiquidGlassSurface(
                            shape = RoundedCornerShape(DesignTokens.Layout.folderPanelRadiusDp),
                            elevation = 0.dp,
                            modifier = Modifier
                                .width(DesignTokens.Layout.folderSideWidthDp)
                                .fillMaxHeight()
                                .padding(start = DesignTokens.Layout.gutterDp, bottom = DesignTokens.Layout.space3xlDp, top = DesignTokens.Layout.spaceXsDp),
                        ) {
                            FolderTreeList(
                                tree = currentTree,
                                activeId = activeFolderId,
                                onSelect = navigateFolder,
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (loading && detail == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = palette.stone, strokeWidth = DesignTokens.Layout.space2xsDp)
                            }
                        } else if (error != null && detail == null) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(DesignTokens.Layout.space6xlDp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                FolderGlyphIcon(tint = palette.ink2, size = DesignTokens.Layout.folderGlyphLargeDp, open = true)
                                Spacer(Modifier.height(DesignTokens.Layout.spaceXlDp))
                                Text(error!!, color = palette.inkBright, fontSize = DesignTokens.TypeSize.body, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(DesignTokens.Layout.space2xlDp))
                                Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceLgDp)) {
                                    FolderActionButton(
                                        label = "回到根目录",
                                        primary = true,
                                        onClick = { navigateFolder(currentTree?.rootId.orEmpty()) },
                                    )
                                    FolderActionButton(
                                        label = "重试",
                                        primary = false,
                                        onClick = { revision++ },
                                    )
                                }
                            }
                        } else if (detail != null) {
                            val d = detail!!
                            val folder = d.folder
                            val isPureCategory = folder.directTracks == 0 && folder.totalTracks > 0
                            val isMixed = folder.directTracks > 0 && folder.childCount > 0
                            val effSort = trackSort.ifBlank { if (d.listening.byTitle) "title" else "source" }
                            val filteredTracks = remember(d.tracks, trackFilter) {
                                val k = trackFilter.trim().lowercase()
                                if (k.isEmpty()) d.tracks
                                else d.tracks.filter { "${it.title} ${it.artist} ${it.album}".lowercase().contains(k) }
                            }
                            val selection = rememberTrackSelection("folder:" + activeFolderId, filteredTracks)
                            val bottomPad = contentBottomClearance(hasNowBar = currentTrackId != null || selection.active)
                            val activeRuleBadges = remember(d.randomExcluded, d.inheritedFrom, d.listening) {
                                buildList {
                                    if (d.randomExcluded) add("不参与随机")
                                    else if (d.inheritedFrom != null) add("继承排除：${d.inheritedFrom.name}")
                                    if (d.listening.ordered) add("顺序播一次")
                                    if (d.listening.remember) add("跨设备记进度")
                                    if (d.listening.byTitle) add("默认按歌名排序")
                                }
                            }
                            val galleryCols = if (isWide) 4 else 2

                            LazyColumn(
                                flingBehavior = rememberIosFlingBehavior(),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = DesignTokens.Layout.gutterDp,
                                    end = DesignTokens.Layout.gutterDp,
                                    top = if (crumbs.size > 1) DesignTokens.Layout.spaceXlDp else DesignTokens.Layout.spaceLgDp,
                                    bottom = bottomPad,
                                ),
                            ) {
                                // Hero 卡片（单层通透玻璃、一体化封套、左图右文零留白、去重无多余徽章）
                                item(key = "hero_${folder.id}") {
                                    LiquidGlassSurface(
                                        shape = RoundedCornerShape(DesignTokens.Layout.folderTreeToggleDp),
                                        elevation = 0.dp,
                                        modifier = Modifier.fillMaxWidth().padding(bottom = DesignTokens.Layout.space2xlDp),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = DesignTokens.Layout.space3xlDp, vertical = DesignTokens.Layout.folderGlyphDp),
                                            verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.space2xlDp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.space2xlDp),
                                            ) {
                                                FolderSleeveArtwork(
                                                    node = folder,
                                                    pocketRadius = DesignTokens.Layout.folderPillRadiusDp,
                                                    modifier = Modifier.width(DesignTokens.Layout.folderCardWidthDp),
                                                )
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceXsDp),
                                                ) {
                                                    if (folder.sourceName.isNotBlank() && folder.sourceName != folder.name) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceSmDp),
                                                        ) {
                                                            SourceBadgeIcon(
                                                                source = if (folder.source == "files") "folder" else folder.source,
                                                                size = DesignTokens.Layout.space3xlDp,
                                                            )
                                                            Text(
                                                                text = folder.sourceName,
                                                                color = palette.ink2,
                                                                fontSize = DesignTokens.TypeSize.folderSmall,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = folder.name,
                                                        color = palette.inkBright,
                                                        fontSize = DesignTokens.TypeSize.versionNumber,
                                                        lineHeight = DesignTokens.TypeSize.lyricActive,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    val duration = remember(d.tracks) { totalDurationText(d.tracks.sumOf { it.durationMs }) }
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceLgDp),
                                                        verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.folderBarDp),
                                                    ) {
                                                        if (folder.childCount > 0) FolderMeta("", folder.childCount, " 个子目录")
                                                        if (folder.directTracks > 0) FolderMeta("", folder.directTracks, " 首本层歌曲")
                                                        if (folder.totalTracks > folder.directTracks) FolderMeta("共 ", folder.totalTracks, " 首")
                                                        if (duration.isNotEmpty()) FolderMeta(duration)
                                                        if (d.randomExcluded || d.inheritedFrom != null) {
                                                            FolderMeta(
                                                                if (d.randomExcluded) "不参与随机" else "继承排除：${d.inheritedFrom?.name}",
                                                                color = palette.stone,
                                                            )
                                                        }
                                                    }
                                                    ListAboutBlock(d.about, Modifier.padding(top = DesignTokens.Layout.spaceSmDp))
                                                }
                                            }

                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
                                                verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
                                            ) {
                                                if (isPureCategory) {
                                                    FolderActionButton(
                                                        label = "播放全部（${grouped(folder.totalTracks)} 首）",
                                                        primary = true,
                                                        withPlayIcon = true,
                                                        onClick = { playFolder(folder.id, true) },
                                                    )
                                                } else if (folder.directTracks > 0) {
                                                    FolderActionButton(
                                                        label = if (isMixed) "播放当前（${grouped(folder.directTracks)} 首）" else "播放文件夹",
                                                        primary = true,
                                                        withPlayIcon = true,
                                                        onClick = { playFolder(folder.id, false) },
                                                    )
                                                    if (isMixed) {
                                                        FolderActionButton(
                                                            label = "含子目录（${grouped(folder.totalTracks)} 首）",
                                                            primary = false,
                                                            onClick = { playFolder(folder.id, true) },
                                                        )
                                                    }
                                                }
                                                if (d.resume != null && d.listening.remember) {
                                                    FolderActionButton(
                                                        label = if (isMixed && d.resume.recursive) "含子目录从头放" else "按顺序从头放",
                                                        primary = false,
                                                        onClick = { playFolder(folder.id, isPureCategory || d.resume.recursive, restart = true) },
                                                    )
                                                }
                                                if (folder.totalTracks > 0) {
                                                    FolderAddAll(folder.id, folder.totalTracks)
                                                }
                                            }
                                        }
                                    }
                                }

                                val resume = d.resume
                                if (d.listening.remember && resume != null && folder.totalTracks > 0) {
                                    item(key = "resume_${folder.id}") {
                                        val resumeTrack = d.tracks.firstOrNull { resume.trackId.isNotBlank() && it.id == resume.trackId }
                                        val resumeDurationMs = resumeTrack?.durationMs ?: 0L
                                        val progressRatio = if (resumeDurationMs > 0L) {
                                            (resume.positionMs.toFloat() / resumeDurationMs.toFloat()).coerceIn(0.02f, 1f)
                                        } else 0f
                                        LiquidGlassSurface(
                                            shape = RoundedCornerShape(DesignTokens.Layout.space3xlDp),
                                            elevation = 0.dp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = DesignTokens.Layout.spaceXlDp)
                                                .clickable {
                                                    playFolder(folder.id, isPureCategory || resume.recursive, resume)
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = DesignTokens.Layout.space3xlDp, vertical = DesignTokens.Layout.folderGlyphSmallDp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceLgDp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(DesignTokens.Layout.spaceSmDp)
                                                        .clip(CircleShape)
                                                        .background(palette.stone),
                                                )
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.folderBarDp)) {
                                                    Text(
                                                        "继续上次：第 ${resume.index + 1} 首 · ${resume.title}",
                                                        color = palette.inkBright,
                                                        fontSize = DesignTokens.TypeSize.folderBody,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        "进度 ${formatDuration(resume.positionMs)}" +
                                                            (if (resumeDurationMs > 0L) " / ${formatDuration(resumeDurationMs)}" else "") +
                                                            (if (resume.recursive && isMixed) " · 含子目录" else "") + " · 跨设备同步续播",
                                                        color = palette.ink2,
                                                        fontSize = DesignTokens.TypeSize.micro,
                                                    )
                                                    if (progressRatio > 0f) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(top = DesignTokens.Layout.space2xsDp)
                                                                .height(DesignTokens.Layout.folderBarDp)
                                                                .clip(RoundedCornerShape(DesignTokens.Layout.folderBarDp))
                                                                .background(palette.ink.copy(alpha = 0.12f)),
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth(progressRatio)
                                                                    .fillMaxHeight()
                                                                    .clip(RoundedCornerShape(DesignTokens.Layout.folderBarDp))
                                                                    .background(palette.stone),
                                                            )
                                                        }
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .height(DesignTokens.Layout.folderResumeHeightDp)
                                                        .clip(RoundedCornerShape(DesignTokens.Layout.space3xlDp))
                                                        .background(palette.stone)
                                                        .padding(horizontal = DesignTokens.Layout.folderGlyphSmallDp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text("继续播放", color = palette.inkOnStone, fontSize = DesignTokens.TypeSize.folderSmall, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }

                                // 规则折叠条（克制单行，无营销副标题，原生 TfSwitch）
                                item(key = "rules_${folder.id}") {
                                    LiquidGlassSurface(
                                        shape = RoundedCornerShape(DesignTokens.Layout.space3xlDp),
                                        elevation = 0.dp,
                                        modifier = Modifier.fillMaxWidth().padding(bottom = DesignTokens.Layout.spaceXsDp),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = DesignTokens.Layout.folderTouchDp)
                                                    .clickable { rulesOpen = !rulesOpen }
                                                    .padding(horizontal = DesignTokens.Layout.folderGlyphDp, vertical = DesignTokens.Layout.spaceLgDp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
                                            ) {
                                                Text(
                                                    text = "顺序与进度 · 排除随机",
                                                    color = if (rulesOpen) palette.inkBright else palette.ink2,
                                                    fontSize = DesignTokens.TypeSize.folderBody,
                                                    fontWeight = FontWeight(540),
                                                )
                                                if (activeRuleBadges.isNotEmpty()) {
                                                    Row(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.folderChipPadDp),
                                                    ) {
                                                        activeRuleBadges.forEach { badge ->
                                                            val warn = badge.contains("随机") || badge.contains("排除")
                                                            Box(
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(DesignTokens.Layout.spaceSmDp))
                                                                    .background(if (warn) palette.stone.copy(alpha = 0.16f) else palette.ink.copy(alpha = 0.08f))
                                                                    .padding(horizontal = DesignTokens.Layout.folderTagRadiusDp, vertical = DesignTokens.Layout.space2xsDp),
                                                            ) {
                                                                Text(
                                                                    text = badge,
                                                                    color = if (warn) palette.stone else palette.ink,
                                                                    fontSize = DesignTokens.TypeSize.folderMicro,
                                                                    fontWeight = FontWeight.Medium,
                                                                    maxLines = 1,
                                                                )
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                                TfVectorIcon(
                                                    icon = if (rulesOpen) TfIcon.ChevronDown else TfIcon.ChevronRight,
                                                    tint = palette.ink3,
                                                    size = DesignTokens.Layout.folderGlyphSmallDp,
                                                )
                                            }

                                            AnimatedVisibility(
                                                visible = rulesOpen,
                                                enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 420f)) + fadeIn(tween(180)),
                                                exit = shrinkVertically(spring(dampingRatio = 0.90f, stiffness = 460f)) + fadeOut(tween(140)),
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = DesignTokens.Layout.folderGlyphDp, end = DesignTokens.Layout.folderGlyphDp, bottom = DesignTokens.Layout.space2xlDp, top = DesignTokens.Layout.space2xsDp),
                                                    verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.folderPillRadiusDp),
                                                ) {
                                                    val inherited = d.inheritedFrom
                                                    if (inherited != null) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(DesignTokens.Layout.spaceLgDp))
                                                                .background(palette.ink.copy(alpha = 0.06f))
                                                                .padding(horizontal = DesignTokens.Layout.folderPillRadiusDp, vertical = DesignTokens.Layout.folderIndentDp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                        ) {
                                                            Text(
                                                                "上级目录「${inherited.name}」已排除随机播放。关闭本层开关也不会恢复随机播放。",
                                                                color = palette.ink,
                                                                fontSize = DesignTokens.TypeSize.folderSmall,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            Text(
                                                                "前往上级目录",
                                                                color = palette.stone,
                                                                fontSize = DesignTokens.TypeSize.folderSmall,
                                                                fontWeight = FontWeight.SemiBold,
                                                                modifier = Modifier.clickable { navigateFolder(inherited.id) },
                                                            )
                                                        }
                                                    }
                                                    FolderRuleSwitchRow(
                                                        title = "此目录及子目录不参与音乐随机",
                                                        subtitle = "适合有声书、相声、故事等目录，开启后自动向下继承到所有子文件夹；主动播放照常。",
                                                        checked = d.randomExcluded,
                                                        enabled = !policyBusy && !loading,
                                                        onToggle = { next ->
                                                            scope.launch {
                                                                policyBusy = true
                                                                policyError = null
                                                                repository?.setFolderRandomExclusion(d.listId, next)
                                                                    ?.onSuccess { revision++ }
                                                                    ?.onFailure { policyError = it.message }
                                                                policyBusy = false
                                                            }
                                                        },
                                                    )
                                                    FolderRuleSwitchRow(
                                                        title = "按顺序播放一次",
                                                        subtitle = "仅作用于当前文件夹：播放到最后一首即停止。",
                                                        checked = d.listening.ordered,
                                                        enabled = !policyBusy && !loading,
                                                        onToggle = { next -> updateListening { it.copy(ordered = next) } },
                                                    )
                                                    FolderRuleSwitchRow(
                                                        title = "跨设备记住播放进度",
                                                        subtitle = "仅作用于当前文件夹：记住上次听到哪一首和位置，听完自动续下一首。",
                                                        checked = d.listening.remember,
                                                        enabled = !policyBusy && !loading,
                                                        onToggle = { next -> updateListening { it.copy(remember = next) } },
                                                    )
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceXlDp),
                                                    ) {
                                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.space2xsDp)) {
                                                            Text("默认曲目排序", color = palette.inkBright, fontSize = DesignTokens.TypeSize.folderBody, fontWeight = FontWeight.Medium)
                                                            Text("按歌名排序时，第 2 集排在第 10 集前。", color = palette.ink3, fontSize = DesignTokens.TypeSize.folderTiny)
                                                        }
                                                        SettingPickIndexButton(
                                                            options = listOf("目录原序", "按歌名排序"),
                                                            selectedIndex = if (d.listening.byTitle) 1 else 0,
                                                            enabled = !policyBusy && !loading,
                                                            modifier = Modifier.width(DesignTokens.Layout.folderSortWidthDp),
                                                            onSelectIndex = { i -> if ((i == 1) != d.listening.byTitle) updateListening { it.copy(byTitle = i == 1) } },
                                                        )
                                                    }
                                                    if (!policyError.isNullOrBlank()) {
                                                        Text(policyError!!, color = palette.bad, fontSize = DesignTokens.TypeSize.micro)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (d.children.isNotEmpty()) {
                                    item(key = "sub_head") {
                                        FolderSectionHead("子文件夹", d.children.size) {
                                                if (folder.id != "fld:all") {
                                                    FolderSortPick(childSorts, childSort) { childSort = it }
                                                }
                                                // 画廊 / 列表视图切换
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(DesignTokens.Layout.folderIndentDp))
                                                        .background(palette.ink.copy(alpha = 0.08f))
                                                        .padding(DesignTokens.Layout.folderBarDp),
                                                ) {
                                                    LayoutToggleIcon(
                                                        selected = childGallery,
                                                        isGrid = true,
                                                        onClick = { childGallery = true },
                                                    )
                                                    LayoutToggleIcon(
                                                        selected = !childGallery,
                                                        isGrid = false,
                                                        onClick = { childGallery = false },
                                                    )
                                                }
                                        }
                                    }

                                    if (childGallery) {
                                        val chunked = d.children.chunked(galleryCols)
                                        keyedItemsIndexed(chunked, key = { idx, row -> "row_${idx}_${row.first().id}" }) { _, rowItems ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(bottom = DesignTokens.Layout.space2xlDp),
                                                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceXlDp),
                                            ) {
                                                rowItems.forEach { child ->
                                                    FolderGalleryCard(
                                                        child = child,
                                                        modifier = Modifier.weight(1f),
                                                        onOpen = { navigateFolder(child.id) },
                                                        onPlay = { playFolder(child.id, child.directTracks == 0) },
                                                    )
                                                }
                                                repeat(galleryCols - rowItems.size) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    } else {
                                        keyedItems(d.children, key = { "child_${it.id}" }) { child ->
                                            LiquidGlassSurface(
                                                shape = RoundedCornerShape(DesignTokens.Layout.space2xlDp),
                                                elevation = 0.dp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = DesignTokens.Layout.spaceXlDp)
                                                    .clickable { navigateFolder(child.id) },
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = DesignTokens.Layout.spaceLgDp, vertical = DesignTokens.Layout.spaceMdDp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.folderPillRadiusDp),
                                                ) {
                                                    FolderSleeveArtwork(
                                                        node = child,
                                                        pocketRadius = DesignTokens.Layout.folderIndentDp,
                                                        withSleeve = false,
                                                        modifier = Modifier.size(DesignTokens.Layout.folderChildArtDp),
                                                    )
                                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.space2xsDp)) {
                                                        Text(
                                                            text = child.name,
                                                            color = palette.inkBright,
                                                            fontSize = DesignTokens.TypeSize.folderTitle,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        val sub = buildString {
                                                            if (child.childCount > 0) append("${grouped(child.childCount)} 个目录 · ")
                                                            append("${grouped(child.totalTracks)} 首")
                                                            if (child.randomExcluded || child.inheritedExcluded) append(" · 不参与随机")
                                                        }
                                                        Text(sub, color = palette.ink2, fontSize = DesignTokens.TypeSize.micro, maxLines = 1)
                                                    }
                                                    if (child.totalTracks > 0) {
                                                        FluidPlayCircleButton(
                                                            size = DesignTokens.Layout.folderRowIconDp,
                                                            darkGlass = false,
                                                            onClick = { playFolder(child.id, child.directTracks == 0) },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // 本层歌曲列表
                                if (d.children.isEmpty() && d.tracks.isEmpty()) {
                                    item(key = "folder_empty") {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = DesignTokens.Layout.space6xlDp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceXlDp),
                                        ) {
                                            FolderGlyphIcon(tint = palette.ink2, size = DesignTokens.Layout.folderRowIconDp, open = true)
                                            Text("这个目录里暂时没有可播放的曲目。", color = palette.ink2, fontSize = DesignTokens.TypeSize.body)
                                        }
                                    }
                                }
                                if (d.tracks.isNotEmpty()) {
                                    item(key = "tracks_head") {
                                        Column(Modifier.padding(bottom = DesignTokens.Layout.spaceSmDp)) {
                                            FolderSectionHead("本层歌曲", filteredTracks.size) {
                                                FolderSortPick(trackSorts, effSort) { trackSort = it }
                                                BatchSelectButton(selection, filteredTracks, radius = DesignTokens.Layout.dockBottomMarginDp)
                                            }
                                            if (d.tracks.size > 8) {
                                                LiquidGlassSurface(
                                                    shape = RoundedCornerShape(DesignTokens.Layout.spaceXlDp),
                                                    elevation = 0.dp,
                                                    modifier = Modifier.fillMaxWidth().height(DesignTokens.Layout.folderSearchHeightDp),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxSize().padding(horizontal = DesignTokens.Layout.spaceXlDp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
                                                    ) {
                                                        TfVectorIcon(icon = TfIcon.Search, tint = palette.ink2, size = DesignTokens.Layout.folderGlyphDp)
                                                        BasicTextField(
                                                            value = trackFilter,
                                                            onValueChange = { trackFilter = it },
                                                            singleLine = true,
                                                            textStyle = TextStyle(color = palette.ink, fontSize = DesignTokens.TypeSize.folderBody),
                                                            cursorBrush = SolidColor(palette.stone),
                                                            modifier = Modifier.weight(1f),
                                                            decorationBox = { inner ->
                                                                if (trackFilter.isEmpty()) {
                                                                    Text("定位歌曲，按本层顺序连播", color = palette.ink3, fontSize = DesignTokens.TypeSize.folderBody)
                                                                }
                                                                inner()
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (filteredTracks.isEmpty()) item(key = "tracks_none") {
                                        Text("当前目录下没有匹配的歌曲。", color = palette.ink2, fontSize = DesignTokens.TypeSize.body)
                                    }
                                    keyedItemsIndexed(filteredTracks, key = { _, t -> "tr_${t.id}" }) { idx, track ->
                                        val batch = batchRow(selection, track)
                                        val active = track.id == currentTrackId
                                        val favorite = favorites[track.id] ?: track.isFavorite
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .then(batch?.modifier ?: Modifier
                                                        .clip(RoundedCornerShape(DesignTokens.Layout.spaceXlDp))
                                                        .background(if (active) palette.ink.copy(alpha = 0.08f) else Color.Transparent)
                                                        .clickable {
                                                            playJob?.cancel()
                                                            if (d.tracks.size > ListRules.MAX_QUEUE) {
                                                                android.widget.Toast.makeText(context, "一次最多播放 20,000 首，请选择较小的歌单", android.widget.Toast.LENGTH_SHORT).show()
                                                                return@clickable
                                                            }
                                                            val index = if (trackFilter.isBlank()) idx else d.tracks.indexOfFirst { it.id == track.id }
                                                            if (index < 0) return@clickable
                                                            onPlayFolderQueue(
                                                                d.tracks,
                                                                index,
                                                                0L,
                                                                d.listId,
                                                                d.listening.ordered,
                                                            )
                                                        })
                                                    .padding(horizontal = DesignTokens.Layout.spaceSmDp, vertical = DesignTokens.Layout.spaceMdDp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceLgDp),
                                            ) {
                                                Box(
                                                    modifier = Modifier.size(DesignTokens.Layout.folderTouchDp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    CoverArtwork(
                                                        artwork = track.artwork,
                                                        size = DesignTokens.Layout.folderTouchDp,
                                                        cornerRadius = DesignTokens.Layout.spaceMdDp,
                                                        coverUrl = track.coverUrl,
                                                    )
                                                    if (active) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxSize()
                                                                .clip(RoundedCornerShape(DesignTokens.Layout.spaceMdDp))
                                                                .background(Color.Black.copy(alpha = 0.45f)),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            PlayingEqBars(color = palette.stone)
                                                        }
                                                    }
                                                }
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        text = track.title,
                                                        color = when {
                                                            !active -> palette.inkBright
                                                            batch?.checked == true -> palette.stoneHi
                                                            else -> palette.stone
                                                        },
                                                        fontSize = DesignTokens.TypeSize.folderTitle,
                                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    MvLine(track, interactive = batch == null) {
                                                        Text(
                                                            text = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                                                            color = palette.ink2,
                                                            fontSize = DesignTokens.TypeSize.micro,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = formatDuration(track.durationMs),
                                                    color = palette.ink3,
                                                    fontSize = DesignTokens.TypeSize.micro,
                                                )
                                                if (batch != null) {
                                                    Spacer(Modifier.width(DesignTokens.Layout.folderRowIconDp))
                                                    BatchCheck(batch, DesignTokens.Layout.folderRowIconDp)
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(DesignTokens.Layout.folderRowIconDp)
                                                            .clip(CircleShape)
                                                            .clickable { favoriteAction?.invoke(track.copy(isFavorite = favorite)) },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        TfVectorIcon(
                                                            icon = if (favorite) TfIcon.HeartFilled else TfIcon.HeartOutline,
                                                            tint = if (favorite) palette.heart else palette.ink3,
                                                            size = DesignTokens.Layout.space3xlDp,
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(DesignTokens.Layout.folderRowIconDp)
                                                            .clip(CircleShape)
                                                            .clickable { onOpenTrackMenu(track) },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        TfVectorIcon(icon = TfIcon.MoreDots, tint = palette.ink2, size = DesignTokens.Layout.space3xlDp)
                                                    }
                                                }
                                            }
                                            if (idx < filteredTracks.lastIndex) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = DesignTokens.Layout.folderRowIndentDp)
                                                        .height(DesignTokens.Layout.folderDividerDp)
                                                        .background(palette.ink.copy(alpha = 0.08f)),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 真透明液态玻璃底部抽屉（复用项目原生 GlassBottomSheet + 实时背景模糊）
        val activeTree = tree
        GlassBottomSheet(
            visible = treeSheetOpen && activeTree != null,
            title = "目录树",
            onDismiss = { treeSheetOpen = false },
        ) {
            if (activeTree != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = DesignTokens.Layout.folderListMinDp, max = DesignTokens.Layout.folderListMaxDp),
                ) {
                    FolderTreeList(
                        tree = activeTree,
                        activeId = activeFolderId,
                        onSelect = navigateFolder,
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderGalleryCard(
    child: FolderNodePayload,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(DesignTokens.Layout.space2xlDp))
            .clickable(onClick = onOpen),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            FolderSleeveArtwork(
                node = child,
                pocketRadius = DesignTokens.Layout.spaceXlDp,
                modifier = Modifier.fillMaxWidth(),
            )
            if (child.totalTracks > 0) {
                FluidPlayCircleButton(
                    size = DesignTokens.Layout.folderGlyphLargeDp,
                    darkGlass = true,
                    onClick = onPlay,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = DesignTokens.Layout.spaceLgDp, bottom = DesignTokens.Layout.spaceXsDp),
                )
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = DesignTokens.Layout.space2xsDp),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.space2xsDp),
        ) {
            Text(
                text = child.name,
                color = palette.inkBright,
                fontSize = DesignTokens.TypeSize.folderNote,
                lineHeight = DesignTokens.TypeSize.captionLineHeight,
                fontWeight = FontWeight(560),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = buildString {
                if (child.childCount > 0) append("${grouped(child.childCount)} 个目录 · ")
                append("${grouped(child.totalTracks)} 首")
                if (child.randomExcluded || child.inheritedExcluded) append(" · 不参与随机")
            }
            Text(
                text = sub,
                color = palette.ink2,
                fontSize = DesignTokens.TypeSize.micro,
                lineHeight = DesignTokens.TypeSize.microLineHeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val childSorts = listOf("name" to "名称顺序", "added" to "最近收录", "tracks" to "曲目数最多")
private val trackSorts = listOf("source" to "目录原序", "title" to "按歌名排序", "added" to "最近收录")

/** 一批歌的总时长，写法同网页 `formatTotalDuration`；没有时长时留空。 */
internal fun totalDurationText(ms: Long): String {
    val minutes = Math.round(ms / 60_000.0)
    return when {
        ms <= 0L -> ""
        minutes < 60 -> "${minutes.coerceAtLeast(1)} 分钟"
        minutes % 60 == 0L -> "${minutes / 60} 小时"
        else -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
    }
}

/** 封面右边的一小段信息：数字加粗，段与段之间只留空。 */
@Composable
private fun FolderMeta(before: String, count: Int? = null, after: String = "", color: Color = LocalPalette.current.ink2) {
    val bright = LocalPalette.current.ink
    Text(
        text = buildAnnotatedString {
            append(before)
            if (count != null) withStyle(SpanStyle(color = bright, fontWeight = FontWeight.SemiBold)) { append(grouped(count)) }
            append(after)
        },
        color = color,
        fontSize = DesignTokens.TypeSize.folderSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 「子文件夹」「本层歌曲」的标题行；放不下时右边的工具换到下一行。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderSectionHead(title: String, count: Int, tools: @Composable () -> Unit) {
    val palette = LocalPalette.current
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = DesignTokens.Layout.space4xlDp, bottom = DesignTokens.Layout.spaceXlDp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
    ) {
        Row(
            modifier = Modifier.align(Alignment.CenterVertically),
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.folderTagRadiusDp),
        ) {
            Text(
                text = title,
                color = palette.inkBright,
                fontSize = DesignTokens.TypeSize.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.alignByBaseline(),
            )
            Text(
                text = grouped(count),
                color = palette.ink3,
                fontSize = DesignTokens.TypeSize.caption,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
        ) { tools() }
    }
}

@Composable
private fun FolderSortPick(choices: List<Pair<String, String>>, value: String, onPick: (String) -> Unit) {
    SettingPickIndexButton(
        options = choices.map { it.second },
        selectedIndex = choices.indexOfFirst { it.first == value }.coerceAtLeast(0),
        onSelectIndex = { onPick(choices[it].first) },
        modifier = Modifier.width(DesignTokens.Layout.folderSortWidthDp),
    )
}

@Composable
private fun FolderNotice(title: String, body: String, action: @Composable () -> Unit = {}) {
    val palette = LocalPalette.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(DesignTokens.Layout.gutterDp),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
    ) {
        Text(title, color = palette.inkBright, fontSize = DesignTokens.TypeSize.body, fontWeight = FontWeight.SemiBold)
        Text(body, color = palette.ink2, fontSize = DesignTokens.TypeSize.folderNote)
        action()
    }
}

@Composable
private fun LayoutToggleIcon(
    selected: Boolean,
    isGrid: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(width = DesignTokens.Layout.space6xlDp, height = DesignTokens.Layout.space5xlDp)
            .clip(RoundedCornerShape(DesignTokens.Layout.spaceSmDp))
            .background(if (selected) palette.ink.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(DesignTokens.Layout.folderGlyphSmallDp)) {
            val tint = if (selected) palette.inkBright else palette.ink3
            val sw = DesignTokens.Layout.folderGlyphStrokeDp.toPx()
            if (isGrid) {
                val g = size.width * 0.42f
                val off = size.width * 0.58f
                drawRect(tint, topLeft = Offset.Zero, size = androidx.compose.ui.geometry.Size(g, g), style = Stroke(sw))
                drawRect(tint, topLeft = Offset(off, 0f), size = androidx.compose.ui.geometry.Size(g, g), style = Stroke(sw))
                drawRect(tint, topLeft = Offset(0f, off), size = androidx.compose.ui.geometry.Size(g, g), style = Stroke(sw))
                drawRect(tint, topLeft = Offset(off, off), size = androidx.compose.ui.geometry.Size(g, g), style = Stroke(sw))
            } else {
                listOf(0.2f, 0.5f, 0.8f).forEach { y ->
                    drawLine(tint, Offset(0f, size.height * y), Offset(size.width, size.height * y), strokeWidth = sw, cap = StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun FolderActionButton(
    label: String,
    primary: Boolean,
    withPlayIcon: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .height(DesignTokens.Layout.folderToolbarHeightDp)
            .clip(RoundedCornerShape(DesignTokens.Layout.folderToolbarRadiusDp))
            .background(if (primary) palette.stone else palette.ink.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = if (primary) DesignTokens.Layout.gutterDp else DesignTokens.Layout.folderGlyphDp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceSmDp),
    ) {
        if (withPlayIcon) {
            TfVectorIcon(
                icon = TfIcon.Play,
                tint = if (primary) palette.inkOnStone else palette.inkBright,
                size = DesignTokens.Layout.folderGlyphSmallDp,
            )
        }
        Text(
            text = label,
            color = if (primary) palette.inkOnStone else palette.inkBright,
            fontSize = DesignTokens.TypeSize.folderBody,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight(520),
            maxLines = 1,
        )
    }
}

@Composable
private fun FolderRuleSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceXlDp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DesignTokens.Layout.space2xsDp)) {
            Text(title, color = palette.inkBright, fontSize = DesignTokens.TypeSize.folderBody, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.ink3, fontSize = DesignTokens.TypeSize.folderTiny)
        }
        TfSwitch(checked = checked, onCheckedChange = onToggle, enabled = enabled)
    }
}

@Composable
private fun FolderTreeList(
    tree: FolderTreePayload,
    activeId: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var expanded by remember(tree.rootId) { mutableStateOf(setOf(tree.rootId)) }

    val byId = remember(tree.nodes) { tree.nodes.associateBy { it.id } }
    val childrenMap = remember(tree.nodes) { tree.nodes.groupBy { it.parentId } }
    val activePath = remember(activeId, byId) {
        buildSet {
            var cur: String? = activeId
            while (!cur.isNullOrEmpty()) {
                add(cur)
                cur = byId[cur]?.parentId
            }
        }
    }

    LaunchedEffect(activeId, byId) {
        val next = expanded.toMutableSet()
        var cur = byId[activeId]?.parentId.orEmpty()
        while (cur.isNotEmpty()) {
            next.add(cur)
            cur = byId[cur]?.parentId.orEmpty()
        }
        if (tree.rootId.isNotEmpty()) next.add(tree.rootId)
        expanded = next
    }

    val term = query.trim().lowercase()
    val rows = remember(tree, byId, childrenMap, expanded, term, activePath) {
        val allow: Set<String>? = if (term.isEmpty()) null else buildSet {
            for (n in tree.nodes) {
                if (n.name.lowercase().contains(term)) {
                    var cur: String? = n.id
                    while (!cur.isNullOrEmpty()) {
                        add(cur)
                        cur = byId[cur]?.parentId
                    }
                }
            }
        }
        val out = mutableListOf<FlatFolderTreeRow>()
        fun walk(id: String, depth: Int) {
            val node = byId[id] ?: return
            if (allow != null && id !in allow) return
            val kids = childrenMap[id].orEmpty().filter { allow == null || it.id in allow }
            val isOpen = term.isNotEmpty() || id in expanded
            out.add(FlatFolderTreeRow(node, depth, kids.isNotEmpty(), isOpen, id in activePath))
            if (isOpen) {
                for (kid in kids) walk(kid.id, depth + 1)
            }
        }
        if (tree.rootId.isNotEmpty()) walk(tree.rootId, 0)
        out
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DesignTokens.Layout.spaceXlDp, vertical = DesignTokens.Layout.spaceXsDp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val count = (tree.nodes.size - if (tree.multiSource) 1 else 0).coerceAtLeast(0)
            Text("共 $count 个目录", color = palette.ink3, fontSize = DesignTokens.TypeSize.micro)
            Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp)) {
                Text(
                    "定位",
                    color = palette.ink2,
                    fontSize = DesignTokens.TypeSize.micro,
                    modifier = Modifier
                        .clip(RoundedCornerShape(DesignTokens.Layout.folderTagRadiusDp))
                        .clickable {
                            val idx = rows.indexOfFirst { it.node.id == activeId }
                            if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) }
                        }
                        .padding(horizontal = DesignTokens.Layout.spaceSmDp, vertical = DesignTokens.Layout.folderBarDp),
                )
                Text(
                    "全展开",
                    color = palette.ink2,
                    fontSize = DesignTokens.TypeSize.micro,
                    modifier = Modifier
                        .clip(RoundedCornerShape(DesignTokens.Layout.folderTagRadiusDp))
                        .clickable {
                            expanded = tree.nodes.filter { !childrenMap[it.id].isNullOrEmpty() }.map { it.id }.toSet()
                        }
                        .padding(horizontal = DesignTokens.Layout.spaceSmDp, vertical = DesignTokens.Layout.folderBarDp),
                )
                Text(
                    "收起",
                    color = palette.ink2,
                    fontSize = DesignTokens.TypeSize.micro,
                    modifier = Modifier
                        .clip(RoundedCornerShape(DesignTokens.Layout.folderTagRadiusDp))
                        .clickable { expanded = setOf(tree.rootId) }
                        .padding(horizontal = DesignTokens.Layout.spaceSmDp, vertical = DesignTokens.Layout.folderBarDp),
                )
            }
        }

        Box(modifier = Modifier.padding(horizontal = DesignTokens.Layout.spaceLgDp, vertical = DesignTokens.Layout.spaceSmDp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(DesignTokens.Layout.folderGlyphLargeDp)
                    .clip(RoundedCornerShape(DesignTokens.Layout.spaceLgDp))
                    .background(palette.ink.copy(alpha = 0.07f))
                    .padding(horizontal = DesignTokens.Layout.spaceLgDp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceMdDp),
            ) {
                TfVectorIcon(icon = TfIcon.Search, tint = palette.ink3, size = DesignTokens.Layout.space2xlDp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = palette.ink, fontSize = DesignTokens.TypeSize.folderBody),
                    cursorBrush = SolidColor(palette.stone),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("过滤目录", color = palette.ink3, fontSize = DesignTokens.TypeSize.folderBody)
                        inner()
                    },
                )
                if (query.isNotEmpty()) {
                    Text(
                        "清除",
                        color = palette.ink2,
                        fontSize = DesignTokens.TypeSize.micro,
                        modifier = Modifier.clickable { query = "" },
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            flingBehavior = rememberIosFlingBehavior(),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = DesignTokens.Layout.spaceSmDp, vertical = DesignTokens.Layout.spaceXsDp),
        ) {
            keyedItems(rows, key = { it.node.id }) { row ->
                val isActive = row.node.id == activeId
                val guideColor = if (row.onActivePath) palette.ink.copy(alpha = 0.16f) else palette.ink.copy(alpha = 0.09f)
                val pillShape = RoundedCornerShape(DesignTokens.Layout.folderPillRadiusDp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(row.node.id) },
                ) {
                    // 优雅圆角拐弯树枝导轨（Curved L-Branch），在激活玻璃焦片处自然避让
                    if (row.depth > 0 && !isActive) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val sw = DesignTokens.Layout.folderLineDp.toPx()
                            for (lvl in 0 until row.depth - 1) {
                                val x = (17 + lvl * 16).dp.toPx()
                                drawLine(
                                    color = guideColor,
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = sw,
                                )
                            }
                            val ex = (17 + (row.depth - 1) * 16).dp.toPx()
                            val midY = size.height * 0.52f
                            val r = DesignTokens.Layout.spaceSmDp.toPx().coerceAtMost(midY)
                            val elbow = Path().apply {
                                moveTo(ex, 0f)
                                lineTo(ex, midY - r)
                                quadraticTo(ex, midY, ex + r, midY)
                                lineTo(ex + DesignTokens.Layout.folderIndentDp.toPx(), midY)
                            }
                            drawPath(elbow, color = guideColor, style = Stroke(width = sw, cap = StrokeCap.Round))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(pillShape)
                            .then(
                                if (isActive) {
                                    Modifier
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    palette.stone.copy(alpha = 0.14f),
                                                    palette.ink.copy(alpha = 0.08f),
                                                ),
                                            ),
                                        )
                                        .border(
                                            width = DesignTokens.Layout.folderStrokeDp,
                                            color = Color.White.copy(alpha = if (palette.isDark) 0.16f else 0.65f),
                                            shape = pillShape,
                                        )
                                } else Modifier,
                            ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (8 + row.depth * 16).dp, end = DesignTokens.Layout.spaceLgDp, top = DesignTokens.Layout.spaceMdDp, bottom = DesignTokens.Layout.spaceMdDp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DesignTokens.Layout.spaceSmDp),
                        ) {
                            if (row.hasChildren) {
                                Box(
                                    modifier = Modifier
                                        .size(DesignTokens.Layout.folderTreeToggleDp)
                                        .clip(RoundedCornerShape(DesignTokens.Layout.spaceSmDp))
                                        .clickable {
                                            expanded = if (row.node.id in expanded) expanded - row.node.id else expanded + row.node.id
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    TfVectorIcon(
                                        icon = if (row.expanded) TfIcon.ChevronDown else TfIcon.ChevronRight,
                                        tint = palette.ink3,
                                        size = DesignTokens.Layout.folderPillRadiusDp,
                                    )
                                }
                            } else {
                                Spacer(Modifier.width(DesignTokens.Layout.folderTreeToggleDp))
                            }
                            FolderGlyphIcon(
                                tint = if (isActive) palette.stone else palette.ink2,
                                size = DesignTokens.Layout.folderGlyphDp,
                                open = isActive || (row.hasChildren && row.expanded),
                            )
                            val displayName = remember(row.node.name, term, palette.stone) {
                                if (term.isEmpty()) {
                                    buildAnnotatedString { append(row.node.name) }
                                } else {
                                    val idx = row.node.name.lowercase().indexOf(term)
                                    if (idx < 0) buildAnnotatedString { append(row.node.name) }
                                    else buildAnnotatedString {
                                        append(row.node.name.substring(0, idx))
                                        withStyle(SpanStyle(color = palette.stone, fontWeight = FontWeight.Bold)) {
                                            append(row.node.name.substring(idx, idx + term.length))
                                        }
                                        append(row.node.name.substring(idx + term.length))
                                    }
                                }
                            }
                            Text(
                                text = displayName,
                                color = if (isActive) palette.inkBright else palette.ink,
                                fontSize = DesignTokens.TypeSize.folderBody,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (row.node.randomExcluded || row.node.inheritedExcluded) {
                                TfVectorIcon(icon = TfIcon.Mute, tint = palette.ink3, size = DesignTokens.Layout.spaceXlDp)
                            }
                            Text(
                                text = row.node.totalTracks.toString(),
                                color = if (isActive) palette.ink2 else palette.ink3,
                                fontSize = DesignTokens.TypeSize.folderTiny,
                            )
                        }
                    }
                }
            }
        }
    }
}
