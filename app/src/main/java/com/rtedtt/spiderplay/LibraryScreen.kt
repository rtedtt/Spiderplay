package com.rtedtt.spiderplay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    theme: SpiderLayoutTheme,
    battery: BatteryInfo,
    hasPermission: Boolean,
    isLoading: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    requestPermission: () -> Unit,
    tab: LibTab,
    onTab: (LibTab) -> Unit,
    navSelected: Int,
    onNav: (Int) -> Unit,
    selectedFolder: String?,
    onSelectFolder: (String?) -> Unit,
    treeMode: Boolean,
    onTreeMode: (Boolean) -> Unit,
    treeDir: String,
    onTreeDir: (String) -> Unit,
    treeListing: TreeListing,
    folderGroups: List<FolderGroup>,
    onFolderLong: (String, String) -> Unit,
    searchInput: String,
    onSearch: (String) -> Unit,
    onVoice: () -> Unit,
    sortOption: SortOption,
    onSort: (SortOption) -> Unit,
    isGridView: Boolean,
    onGrid: () -> Unit,
    filtered: List<MediaItemModel>,
    visible: List<MediaItemModel>,
    favorites: Set<String>,
    hiddenKeys: Set<String>,
    historyKeys: List<String>,
    playCounts: Map<String, Int>,
    playlists: Map<String, List<String>>,
    selectedPlaylist: String?,
    onSelectPlaylist: (String?) -> Unit,
    onPlaylistNew: () -> Unit,
    onPlaylistRename: (String) -> Unit,
    onPlaylistDelete: (String) -> Unit,
    onPlaylistPlay: (String) -> Unit,
    selectedKeys: Set<String>,
    current: MediaItemModel?,
    isPlaying: Boolean,
    progress: Float,
    onPlay: (MediaItemModel, Boolean) -> Unit,
    onToggleSelect: (MediaItemModel) -> Unit,
    onToggleFav: (MediaItemModel) -> Unit,
    onMore: (MediaItemModel) -> Unit,
    onOpenCurrent: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onSelAddPlaylist: () -> Unit,
    onSelFavorite: () -> Unit,
    onSelVault: () -> Unit,
    onSelDelete: () -> Unit,
    onSelClear: () -> Unit,
    pinExists: Boolean,
    quickFilter: QuickFilter = QuickFilter.ALL,
    onQuickFilter: (QuickFilter) -> Unit = {},
    lockedFolders: Set<String> = emptySet(),
    onSelExtract: () -> Unit = {},
    onSelTags: () -> Unit = {},
    onPlayNext: (MediaItemModel) -> Unit = {}
) {
    val s = LocalSpider.current
    val selectionMode = selectedKeys.isNotEmpty()
    val palette = remember(current?.uniqueKey) { paletteForItem(current) }
    val listState = rememberLazyListState()
    var chromeVisible by remember { mutableStateOf(true) }
    var showSort by remember { mutableStateOf(false) }
    val cinema = theme == SpiderLayoutTheme.CINEMA_DARK

    if (cinema) {
        LaunchedEffect(listState) {
            var prev = 0
            snapshotFlow { listState.firstVisibleItemIndex * 100000 + listState.firstVisibleItemScrollOffset }.collect { v ->
                if (v > prev + 30) chromeVisible = false else if (v < prev - 30) chromeVisible = true
                prev = v
            }
        }
    }
    val showChrome = !cinema || chromeVisible || selectionMode
    val grid = isGridView || cinema
    val homeSource = remember(visible, tab) {
        when (tab) {
            LibTab.VIDEO -> visible.filter { it.isVideo }
            LibTab.MUSIC -> visible.filter { !it.isVideo }
            else -> visible
        }
    }
    val bottomPad = (if (current != null) 190.dp else 120.dp)

    fun click(m: MediaItemModel) {
        if (selectionMode) onToggleSelect(m) else onPlay(m, tab == LibTab.MUSIC && m.isVideo)
    }

    ThemedBackground(palette.primaryGlow, palette.secondaryGlow) {
        Box(Modifier.fillMaxSize()) {
            PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().statusBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (selectionMode) 74.dp else 12.dp, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // الشريط العلوي
                    item(key = "top_chrome") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassCard(Modifier.size(50.dp), cornerRadius = 25.dp, fillAlpha = 0.16f, onClick = onOpenSettings) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.PlayCircleFilled, "SpiderPlay", tint = s.primary, modifier = Modifier.size(28.dp))
                                }
                            }
                            GlassSearchBar(searchInput, onSearch, onVoice, Modifier.weight(1f))
                            Box {
                                GlassCard(Modifier.size(50.dp), cornerRadius = 25.dp, onClick = { showSort = true }) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Sort, "فرز", tint = Color.White, modifier = Modifier.size(22.dp))
                                    }
                                }
                                DropdownMenu(showSort, { showSort = false }, containerColor = Color(0xFF1A1E2B)) {
                                    SortOption.entries.forEach { opt ->
                                        DropdownMenuItem(
                                            text = { Text(opt.label, color = if (sortOption == opt) SpiderCyan else Color.White) },
                                            onClick = { onSort(opt); showSort = false }
                                        )
                                    }
                                }
                            }
                            if (!cinema) {
                                GlassCard(Modifier.size(50.dp), cornerRadius = 25.dp, onClick = onGrid) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(if (isGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView, "طريقة العرض", tint = Color.White, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        }
                    }

                    // التبويبات
                    item(key = "tabs") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(LibTab.entries.toList(), key = { it.name }) { t ->
                                GlassCategoryPill(t.label, tab == t) { onTab(t) }
                            }
                        }
                    }

                    if (!hasPermission) {
                        item(key = "perm") {
                            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                                Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("إذن الوصول للملفات", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    Spacer(Modifier.height(8.dp))
                                    Text("اسمح لـ SpiderPlay بقراءة الفيديوهات والأغاني الموجودة على موبايلك أوفلاين.", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
                                    Spacer(Modifier.height(16.dp))
                                    Button(onClick = requestPermission, colors = ButtonDefaults.buttonColors(containerColor = Color.White)) {
                                        Text("سماح الآن", color = Color(0xFF111318), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else if (isLoading) {
                        item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = s.primary) }
                        }
                    } else {
                        val showHome = (tab == LibTab.ALL || tab == LibTab.VIDEO || tab == LibTab.MUSIC) && searchInput.isBlank()
                        if (showHome) {
                            themedHomeSections(
                                theme = theme, visible = homeSource, featuredSource = filtered, current = current,
                                isPlaying = isPlaying, progress = progress, historyKeys = historyKeys, playCounts = playCounts,
                                battery = battery, selectedKeys = selectedKeys, showFeatured = true,
                                onPlay = onPlay, onLongPress = onToggleSelect, onOpenCurrent = onOpenCurrent, onTogglePlay = onTogglePlay
                            )
                        }

                        if (tab == LibTab.ALL || tab == LibTab.VIDEO || tab == LibTab.MUSIC) {
                            item(key = "quick_filters") {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    QuickFilter.entries.forEach { f -> GlassCategoryPill(f.label, quickFilter == f) { onQuickFilter(f) } }
                                }
                            }
                        }
                        when {
                            // ── المجلدات ──
                            tab == LibTab.FOLDERS -> {
                                item(key = "folder_mode") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        GlassCategoryPill("📁 قائمة مسطحة", !treeMode) { onTreeMode(false) }
                                        GlassCategoryPill("🌳 شجرة المجلدات", treeMode) { onTreeMode(true) }
                                    }
                                }
                                if (treeMode) {
                                    item(key = "tree_crumb") {
                                        GlassCard(
                                            Modifier.fillMaxWidth(), cornerRadius = 16.dp,
                                            onClick = { if (treeDir != storageRoot()) onTreeDir(treeDir.substringBeforeLast('/').ifEmpty { storageRoot() }) }
                                        ) {
                                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Rounded.Home, null, tint = SpiderCyan)
                                                Spacer(Modifier.width(8.dp))
                                                Text(breadcrumbFor(treeDir), color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                                if (treeDir != storageRoot()) Icon(Icons.Rounded.ArrowUpward, "للأعلى", tint = Color.White.copy(alpha = 0.7f))
                                            }
                                        }
                                    }
                                    items(treeListing.dirs, key = { "dir_${it.first}" }) { (path, count) ->
                                        FolderCard(path.substringAfterLast('/'), "$count ملفات", { onTreeDir(path) }, { onFolderLong(path.substringAfterLast('/'), path) })
                                    }
                                    mediaItems(treeListing.files, "tree", grid, selectedKeys, favorites, playCounts, ::click, onToggleSelect, onToggleFav, onMore, onPlayNext)
                                } else if (selectedFolder == null) {
                                    items(folderGroups, key = { "folder_${it.name}" }) { g ->
                                        FolderCard(g.name, "${g.count} ملفات", { onSelectFolder(g.name) }, { onFolderLong(g.name, g.sampleDir) })
                                    }
                                } else {
                                    item(key = "folder_back") {
                                        TextButton(onClick = { onSelectFolder(null) }) {
                                            Icon(Icons.Rounded.ArrowBackIosNew, null, tint = SpiderCyan)
                                            Spacer(Modifier.width(6.dp))
                                            Text("كل المجلدات / $selectedFolder", color = SpiderCyan)
                                        }
                                    }
                                    mediaItems(filtered, "fl", grid, selectedKeys, favorites, playCounts, ::click, onToggleSelect, onToggleFav, onMore, onPlayNext)
                                }
                            }

                            // ── قوائم التشغيل ──
                            tab == LibTab.PLAYLISTS && selectedPlaylist == null -> {
                                item(key = "pl_new") {
                                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, onClick = onPlaylistNew) {
                                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Rounded.Add, null, tint = s.primary)
                                            Spacer(Modifier.width(10.dp))
                                            Text("إنشاء قائمة تشغيل جديدة", color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                items(playlists.keys.toList(), key = { "pl_$it" }) { name ->
                                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, onClick = { onSelectPlaylist(name) }) {
                                        Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            // غلاف القائمة = آخر عنصر أُضيف إليها (الذكية: أول عنصر)
                                            val keys = playlists[name].orEmpty()
                                            val coverItem = (if (isSmartPlaylist(name)) keys.firstOrNull() else keys.lastOrNull())
                                                ?.let { k -> visible.firstOrNull { it.uniqueKey == k } }
                                            if (coverItem != null) MediaThumbnailBox(coverItem, Modifier.size(48.dp), 10)
                                            else Icon(Icons.Rounded.QueueMusic, null, tint = SpiderCyan, modifier = Modifier.size(30.dp))
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(name, color = Color.White, fontWeight = FontWeight.Bold)
                                                Text("${playlists[name]?.size ?: 0} عنصر", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                                            }
                                            IconButton(onClick = { onPlaylistPlay(name) }) { Icon(Icons.Rounded.PlayCircle, "تشغيل", tint = s.primary) }
                                            if (!isSmartPlaylist(name)) {
                                                IconButton(onClick = { onPlaylistRename(name) }) { Icon(Icons.Rounded.Edit, "تسمية", tint = Color.White.copy(alpha = 0.7f)) }
                                                IconButton(onClick = { onPlaylistDelete(name) }) { Icon(Icons.Rounded.Delete, "حذف", tint = Color(0xFFFF6B6B)) }
                                            }
                                        }
                                    }
                                }
                            }
                            tab == LibTab.PLAYLISTS -> {
                                item(key = "pl_back") {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { onSelectPlaylist(null) }) {
                                            Icon(Icons.Rounded.ArrowBackIosNew, null, tint = SpiderCyan)
                                            Spacer(Modifier.width(6.dp))
                                            Text("القوائم / $selectedPlaylist", color = SpiderCyan)
                                        }
                                        Spacer(Modifier.weight(1f))
                                        Button(onClick = { onPlaylistPlay(selectedPlaylist!!) }, colors = ButtonDefaults.buttonColors(containerColor = s.primary)) { Text("▶ تشغيل الكل", color = Color.White) }
                                    }
                                }
                                mediaItems(filtered, "pls", grid, selectedKeys, favorites, playCounts, ::click, onToggleSelect, onToggleFav, onMore, onPlayNext)
                            }

                            // ── باقي التبويبات ──
                            else -> {
                                if (tab == LibTab.VAULT && filtered.isEmpty() || filtered.isEmpty()) {
                                    item(key = "empty") {
                                        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                                            Text(
                                                when (tab) {
                                                    LibTab.VAULT -> "الخزنة فارغة — اختر «نقل للخزنة» من قائمة أي ملف."
                                                    LibTab.MOST_PLAYED -> "لا توجد إحصائيات بعد — شغّل بعض الملفات وسيظهر الأكثر تشغيلاً هنا 🔥"
                                                    else -> "لا توجد ملفات في هذا القسم حالياً."
                                                },
                                                color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(20.dp)
                                            )
                                        }
                                    }
                                } else {
                                    if (tab == LibTab.MOST_PLAYED) item(key = "mp_title") { SectionTitle("الأكثر تشغيلاً 🔥") }
                                    if (showHome) item(key = "all_title") { SectionTitle("كل الملفات") }
                                    mediaItems(filtered, "all", grid, selectedKeys, favorites, playCounts, ::click, onToggleSelect, onToggleFav, onMore, onPlayNext)
                                }
                            }
                        }
                    }
                }
            }

            if (theme.nav == NavKind.CAPSULE || theme.nav == NavKind.WAVE_PILL || theme.nav == NavKind.NEUMORPH || theme.nav == NavKind.EMERALD_TABS || theme.nav == NavKind.CENTER_ACTION) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (current != null) 165.dp else 95.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, theme.bgBottom.copy(alpha = 0.88f), theme.bgBottom.copy(alpha = 0.98f))))
                )
            }

            // الشريط السفلي + المشغل المصغر (يختفيان تلقائياً في السينما عند التمرير)
            AnimatedVisibility(
                visible = showChrome, modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it }, exit = slideOutVertically { it }
            ) {
                Column(Modifier.navigationBarsPadding()) {
                    if (current != null) {
                        AudioMiniPlayer(
                            item = current, isPlaying = isPlaying, progress = progress, onTogglePlay = onTogglePlay,
                            onNext = onNext, onPrevious = onPrevious, onOpenFull = onOpenCurrent,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                        )
                    }
                    ThemedBottomBar(navSelected, onNav)
                }
            }

            // شريط التحديد المتعدد
            AnimatedVisibility(
                visible = selectionMode, modifier = Modifier.align(Alignment.TopCenter),
                enter = slideInVertically { -it }, exit = slideOutVertically { -it }
            ) {
                GlassCard(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth(), cornerRadius = 22.dp, fillAlpha = 0.3f, solidBackdrop = true) {
                    Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onSelClear) { Icon(Icons.Rounded.Close, "إلغاء", tint = Color.White) }
                        Text("${selectedKeys.size} محدد", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IconButton(onClick = onSelAddPlaylist) { Icon(Icons.Rounded.PlaylistAdd, "قائمة", tint = Color.White) }
                        IconButton(onClick = onSelFavorite) { Icon(Icons.Rounded.Favorite, "مفضلة", tint = s.primary) }
                        IconButton(onClick = onSelTags) { Icon(Icons.Rounded.Edit, "وسوم", tint = Color.White) }
                        IconButton(onClick = onSelExtract) { Icon(Icons.Rounded.AudioFile, "استخراج صوت", tint = Color.White) }
                        IconButton(onClick = onSelVault) { Icon(Icons.Rounded.Lock, "خزنة", tint = Color.White) }
                        IconButton(onClick = onSelDelete) { Icon(Icons.Rounded.Delete, "حذف", tint = Color(0xFFFF6B6B)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderCard(name: String, subtitle: String, onClick: () -> Unit, onLong: () -> Unit) {
    val s = LocalSpider.current
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, onClick = onClick, onLongClick = onLong) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Folder, null, tint = SpiderCyan, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = if (s.theme == SpiderLayoutTheme.CLASSIC_VINYL) Color(0xFFF3E3B8) else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                Text(subtitle, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.6f))
        }
    }
}

private fun LazyListScope.mediaItems(
    list: List<MediaItemModel>,
    prefix: String,
    grid: Boolean,
    selected: Set<String>,
    favorites: Set<String>,
    playCounts: Map<String, Int>,
    onClick: (MediaItemModel) -> Unit,
    onLong: (MediaItemModel) -> Unit,
    onFav: (MediaItemModel) -> Unit,
    onMore: (MediaItemModel) -> Unit,
    onPlayNext: (MediaItemModel) -> Unit = {}
) {
    if (grid) {
        val rows = list.chunked(2)
        items(rows, key = { r -> "${prefix}_g_" + r.joinToString("_") { it.uniqueKey } }) { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowItems.forEach { m ->
                    ThemedGridCard(m, selected.contains(m.uniqueKey), { onClick(m) }, { onLong(m) }, Modifier.weight(1f))
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    } else {
        items(list, key = { "${prefix}_${it.uniqueKey}" }) { m ->
            SwipeActionRow(onRight = { onPlayNext(m) }, onLeft = { onFav(m) }, isFav = favorites.contains(m.uniqueKey)) {
                ThemedMediaRow(
                    item = m, isFav = favorites.contains(m.uniqueKey), isSelected = selected.contains(m.uniqueKey),
                    playCount = playCounts[m.uniqueKey] ?: 0,
                    onClick = { onClick(m) }, onLongClick = { onLong(m) }, onFav = { onFav(m) }, onMore = { onMore(m) }
                )
            }
        }
    }
}


/** سحب أفقي سريع: يميناً = التشغيل التالي، يساراً = مفضلة (يرتد الصف تلقائياً بعد التنفيذ). */
@Composable
fun SwipeActionRow(onRight: () -> Unit, onLeft: () -> Unit, isFav: Boolean, content: @Composable () -> Unit) {
    val s = LocalSpider.current
    val haptic = rememberHaptic()
    var dragging by remember { mutableStateOf(false) }
    var raw by remember { mutableFloatStateOf(0f) }
    val off by animateFloatAsState(if (dragging) raw else 0f, label = "swipeRow")
    val rightCb by rememberUpdatedState(onRight)
    val leftCb by rememberUpdatedState(onLeft)
    Box(Modifier.fillMaxWidth()) {
        if (off > 8f) Row(Modifier.matchParentSize().padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PlaylistPlay, null, tint = s.primary, modifier = Modifier.size(26.dp))
            Text("  التشغيل التالي", color = s.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        if (off < -8f) Row(Modifier.matchParentSize().padding(end = 18.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Text(if (isFav) "إزالة من المفضلة  " else "مفضلة  ", color = Color(0xFFFF6B8A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Icon(Icons.Rounded.Favorite, null, tint = Color(0xFFFF6B8A), modifier = Modifier.size(24.dp))
        }
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset(off.toInt(), 0) }.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true; raw = 0f },
                    onDragEnd = {
                        if (raw > 150f) { haptic(); rightCb() } else if (raw < -150f) { haptic(); leftCb() }
                        dragging = false
                    },
                    onDragCancel = { dragging = false }
                ) { change, d -> change.consume(); raw = (raw + d).coerceIn(-220f, 220f) }
            }
        ) { content() }
    }
}
