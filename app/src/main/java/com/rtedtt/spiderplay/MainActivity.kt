package com.rtedtt.spiderplay

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    var isVideoActive: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SpiderPlayApp(
                onVideoStateChanged = { active -> isVideoActive = active }
            )
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isVideoActive) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun SpiderPlayApp(onVideoStateChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { SpiderPrefsManager(context) }

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    var hasPermission by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasPermission = grants.values.any { it }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    var allMedia by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }

    // التبويبات: 0=الكل, 1=فيديو, 2=موسيقى, 3=المجلدات, 4=المفضلة, 5=السجل, 6=الخزنة
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    // حالات المميزات المحفوظة
    var favorites by remember { mutableStateOf(prefs.getFavorites()) }
    var hiddenKeys by remember { mutableStateOf(prefs.getHiddenKeys()) }
    var historyKeys by remember { mutableStateOf(prefs.getHistoryKeys()) }
    var isGridView by remember { mutableStateOf(prefs.isGridView()) }
    var sortOption by remember { mutableStateOf(prefs.getSortOption()) }
    var isVaultUnlocked by remember { mutableStateOf(false) }
    var showVaultPinDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            isLoading = true
            allMedia = loadDeviceMedia(context)
            isLoading = false
        }
    }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }
    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    // Equalizer & LoudnessEnhancer
    var equalizer by remember { mutableStateOf<Equalizer?>(null) }
    var loudnessEnhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }
    var eqBands by remember { mutableStateOf(listOf(0.5f, 0.5f, 0.5f, 0.5f, 0.5f)) }
    var loudnessGain by remember { mutableFloatStateOf(0f) }
    var showEqSheet by remember { mutableStateOf(false) }

    // مؤقت النوم
    var sleepRemainingMin by remember { mutableStateOf<Int?>(null) }
    var showSleepDialog by remember { mutableStateOf(false) }

    var currentItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var showVideoOverlay by remember { mutableStateOf(false) }
    var showFullAudio by remember { mutableStateOf(false) }
    var isMvVideoVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPos by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

    // ربط معادل الصوت بجلسة الصوت
    LaunchedEffect(currentItem) {
        if (currentItem != null && equalizer == null) {
            runCatching {
                val sessionId = exoPlayer.audioSessionId
                if (sessionId != 0) {
                    equalizer = Equalizer(0, sessionId).apply { enabled = true }
                    loudnessEnhancer = LoudnessEnhancer(sessionId).apply { enabled = true }
                }
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { equalizer?.release() }
            runCatching { loudnessEnhancer?.release() }
        }
    }

    // مؤقت النوم التنازلي
    LaunchedEffect(sleepRemainingMin) {
        val mins = sleepRemainingMin
        if (mins != null && mins > 0) {
            delay(60_000L)
            val next = mins - 1
            if (next <= 0) {
                exoPlayer.pause()
                sleepRemainingMin = null
            } else {
                sleepRemainingMin = next
            }
        }
    }

    LaunchedEffect(showVideoOverlay, isPlaying) {
        onVideoStateChanged(showVideoOverlay && isPlaying)
    }

    // تحديث الوقت وحفظ نقطة استئناف الفيديو
    LaunchedEffect(exoPlayer) {
        var tickCount = 0
        while (true) {
            isPlaying = exoPlayer.isPlaying
            currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            duration = exoPlayer.duration.coerceAtLeast(0L)
            tickCount++
            if (tickCount % 5 == 0 && isPlaying) {
                currentItem?.let { item ->
                    if (item.isVideo) {
                        prefs.saveResumePosition(item.uniqueKey, currentPos)
                    }
                }
            }
            delay(400)
        }
    }

    // إصلاح زرار الرجوع في الموبايل (BackHandler الذكي)
    val shouldInterceptBack = showVideoOverlay || showFullAudio || selectedFolder != null || selectedTab != 0
    BackHandler(enabled = shouldInterceptBack) {
        when {
            showVideoOverlay -> {
                exoPlayer.pause()
                showVideoOverlay = false
            }
            showFullAudio -> {
                showFullAudio = false
            }
            selectedFolder != null -> {
                selectedFolder = null
            }
            selectedTab != 0 -> {
                selectedTab = 0
                isVaultUnlocked = false
            }
        }
    }

    fun playMedia(item: MediaItemModel, forceMvMode: Boolean = false) {
        currentItem = item
        historyKeys = prefs.addHistory(item.uniqueKey)
        exoPlayer.setMediaItem(MediaItem.fromUri(item.uri))
        exoPlayer.prepare()
        if (item.isVideo) {
            val savedPos = prefs.getResumePosition(item.uniqueKey)
            if (savedPos > 3000L && (item.durationMs <= 0L || savedPos < item.durationMs - 5000L)) {
                exoPlayer.seekTo(savedPos)
            }
        }
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.play()

        if (forceMvMode) {
            isMvVideoVisible = true
            showVideoOverlay = false
            showFullAudio = true
        } else if (item.isVideo) {
            showVideoOverlay = true
            showFullAudio = false
        } else {
            showVideoOverlay = false
        }
    }

    val filteredMedia = remember(allMedia, selectedTab, selectedFolder, searchQuery, favorites, hiddenKeys, historyKeys, sortOption) {
        val baseList = allMedia.filter { item ->
            val isHidden = hiddenKeys.contains(item.uniqueKey)
            if (selectedTab == 6) {
                isHidden
            } else {
                if (isHidden) return@filter false
                val matchesTab = when (selectedTab) {
                    1 -> item.isVideo
                    2 -> !item.isVideo
                    3 -> selectedFolder == null || item.folderName == selectedFolder
                    4 -> favorites.contains(item.uniqueKey)
                    5 -> historyKeys.contains(item.uniqueKey)
                    else -> true
                }
                val matchesSearch = searchQuery.isBlank() ||
                    item.title.contains(searchQuery, ignoreCase = true) ||
                    item.subtitle.contains(searchQuery, ignoreCase = true)
                matchesTab && matchesSearch
            }
        }

        if (selectedTab == 5) {
            baseList.sortedBy { historyKeys.indexOf(it.uniqueKey) }
        } else {
            when (sortOption) {
                SortOption.NEWEST -> baseList.sortedByDescending { it.dateAdded }
                SortOption.OLDEST -> baseList.sortedBy { it.dateAdded }
                SortOption.NAME_ASC -> baseList.sortedBy { it.title.lowercase() }
                SortOption.SIZE_DESC -> baseList.sortedByDescending { it.sizeBytes }
                SortOption.DURATION_DESC -> baseList.sortedByDescending { it.durationMs }
            }
        }
    }

    fun playAdjacent(step: Int) {
        val current = currentItem ?: return
        val list = filteredMedia.ifEmpty { allMedia.filterNot { hiddenKeys.contains(it.uniqueKey) } }
        val idx = list.indexOfFirst { it.uniqueKey == current.uniqueKey }
        if (idx != -1 && list.isNotEmpty()) {
            val nextIdx = (idx + step + list.size) % list.size
            playMedia(list[nextIdx], forceMvMode = showFullAudio && list[nextIdx].isVideo)
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    playAdjacent(1)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    if (showVideoOverlay && currentItem != null) {
        FullScreenVideoPlayer(
            exoPlayer = exoPlayer,
            item = currentItem!!,
            isPlaying = isPlaying,
            currentPos = currentPos,
            duration = duration,
            speed = playbackSpeed,
            isFavorite = favorites.contains(currentItem!!.uniqueKey),
            onToggleFavorite = { favorites = prefs.toggleFavorite(currentItem!!.uniqueKey) },
            onSpeedChange = {
                playbackSpeed = it
                exoPlayer.setPlaybackSpeed(it)
            },
            onSwitchToAudioOrMv = { mvMode ->
                isMvVideoVisible = mvMode
                showVideoOverlay = false
                showFullAudio = true
            },
            onNext = { playAdjacent(1) },
            onPrevious = { playAdjacent(-1) },
            onClose = {
                exoPlayer.pause()
                showVideoOverlay = false
            }
        )
        return
    }

    if (showFullAudio && currentItem != null) {
        FullScreenAudioPlayer(
            exoPlayer = exoPlayer,
            item = currentItem!!,
            isPlaying = isPlaying,
            currentPos = currentPos,
            duration = duration,
            speed = playbackSpeed,
            isFavorite = favorites.contains(currentItem!!.uniqueKey),
            isMvVideoVisible = isMvVideoVisible,
            sleepRemainingMin = sleepRemainingMin,
            onToggleMvVideo = { isMvVideoVisible = !isMvVideoVisible },
            onExpandFullVideo = {
                showFullAudio = false
                showVideoOverlay = true
            },
            onToggleFavorite = { favorites = prefs.toggleFavorite(currentItem!!.uniqueKey) },
            onOpenEqualizer = { showEqSheet = true },
            onOpenSleepTimer = { showSleepDialog = true },
            onSpeedChange = {
                playbackSpeed = it
                exoPlayer.setPlaybackSpeed(it)
            },
            onNext = { playAdjacent(1) },
            onPrevious = { playAdjacent(-1) },
            onClose = { showFullAudio = false }
        )

        if (showEqSheet) {
            EqualizerBottomSheet(
                bandLevels = eqBands,
                onBandChange = { idx, value ->
                    val mutable = eqBands.toMutableList()
                    if (idx in mutable.indices) mutable[idx] = value
                    eqBands = mutable
                    runCatching {
                        equalizer?.let { eq ->
                            val range = eq.bandLevelRange
                            val minLvl = range[0].toInt()
                            val maxLvl = range[1].toInt()
                            val targetLvl = (minLvl + value * (maxLvl - minLvl)).toInt().toShort()
                            if (idx < eq.numberOfBands) {
                                eq.setBandLevel(idx.toShort(), targetLvl)
                            }
                        }
                    }
                },
                onPresetSelect = { preset ->
                    val presetVals = when (preset) {
                        "بيز قوي" -> listOf(0.92f, 0.78f, 0.50f, 0.55f, 0.65f)
                        "بوب" -> listOf(0.45f, 0.65f, 0.75f, 0.68f, 0.55f)
                        "هيب هوب" -> listOf(0.88f, 0.72f, 0.48f, 0.60f, 0.75f)
                        "صافي" -> listOf(0.40f, 0.50f, 0.72f, 0.82f, 0.80f)
                        else -> listOf(0.5f, 0.5f, 0.5f, 0.5f, 0.5f)
                    }
                    eqBands = presetVals
                    runCatching {
                        equalizer?.let { eq ->
                            val range = eq.bandLevelRange
                            presetVals.forEachIndexed { idx, v ->
                                if (idx < eq.numberOfBands) {
                                    val lvl = (range[0] + v * (range[1] - range[0])).toInt().toShort()
                                    eq.setBandLevel(idx.toShort(), lvl)
                                }
                            }
                        }
                    }
                },
                loudnessGain = loudnessGain,
                onLoudnessChange = { gain ->
                    loudnessGain = gain
                    runCatching {
                        loudnessEnhancer?.setTargetGain((gain * 1500).toInt())
                    }
                },
                onDismiss = { showEqSheet = false }
            )
        }

        if (showSleepDialog) {
            SleepTimerDialog(
                remainingMinutes = sleepRemainingMin,
                onSelectMinutes = { sleepRemainingMin = it },
                onDismiss = { showSleepDialog = false }
            )
        }
        return
    }

    val activePalette = remember(currentItem?.uniqueKey) { paletteForItem(currentItem) }

    GlassAmbientBackground(
        accentPrimary = activePalette.primaryGlow,
        accentSecondary = activePalette.secondaryGlow
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (currentItem != null) 172.dp else 102.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // الشريط العلوي: الشعار + البحث + أزرار الفرز والشبكة والثيمات
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassCard(
                            modifier = Modifier.size(50.dp),
                            cornerRadius = 25.dp,
                            fillAlpha = 0.16f,
                            onClick = { showThemeDialog = true }
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayCircleFilled,
                                    contentDescription = "SpiderPlay",
                                    tint = SpiderCrimson,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        GlassSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            modifier = Modifier.weight(1f)
                        )
                        Box {
                            GlassCard(
                                modifier = Modifier.size(50.dp),
                                cornerRadius = 25.dp,
                                onClick = { showSortMenu = true }
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Sort, contentDescription = "فرز", tint = Color.White, modifier = Modifier.size(22.dp))
                                }
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                                containerColor = Color(0xFF1A1E2B)
                            ) {
                                SortOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = opt.label,
                                                color = if (sortOption == opt) SpiderCyan else Color.White
                                            )
                                        },
                                        onClick = {
                                            sortOption = opt
                                            prefs.setSortOption(opt)
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        GlassCard(
                            modifier = Modifier.size(50.dp),
                            cornerRadius = 25.dp,
                            onClick = {
                                isGridView = !isGridView
                                prefs.setGridView(isGridView)
                            }
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                                    contentDescription = "طريقة العرض",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                // شريط التبويبات الزجاجية (يشمل المفضلة، السجل، والخزنة السرية)
                item {
                    val tabs = listOf("الكل", "فيديو", "موسيقى", "المجلدات", "المفضلة ❤️", "السجل 🕒", "الخزنة 🔒")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(tabs.size) { index ->
                            GlassCategoryPill(
                                label = tabs[index],
                                selected = selectedTab == index,
                                onClick = {
                                    if (index == 6 && !isVaultUnlocked) {
                                        showVaultPinDialog = true
                                    } else {
                                        selectedTab = index
                                        if (index != 3) selectedFolder = null
                                    }
                                }
                            )
                        }
                    }
                }

                if (!hasPermission) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("إذن الوصول للملفات", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "اسمح لـ SpiderPlay بقراءة الفيديوهات والأغاني الموجودة على موبايلك أوفلاين.",
                                    color = Color.White.copy(alpha = 0.75f),
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = { permissionLauncher.launch(requiredPermissions) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White)
                                ) {
                                    Text("سماح الآن", color = Color(0xFF111318), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else if (isLoading) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = SpiderCrimson)
                        }
                    }
                } else {
                    val featured = currentItem ?: filteredMedia.firstOrNull()
                    if (featured != null && selectedTab in listOf(0, 1, 2) && searchQuery.isBlank()) {
                        item {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(205.dp),
                                cornerRadius = 26.dp,
                                onClick = { playMedia(featured) }
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    MediaThumbnailBox(
                                        item = featured,
                                        modifier = Modifier.fillMaxSize(),
                                        cornerRadius = 26
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(
                                                        Color.Black.copy(alpha = 0.12f),
                                                        Color.Black.copy(alpha = 0.85f)
                                                    )
                                                )
                                            )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(18.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(SpiderCrimson.copy(alpha = 0.90f))
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = if (featured.isVideo) "🔥 فيديو مميز" else "🎵 مقطع مميز",
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = featured.title,
                                            color = Color.White,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier = Modifier.basicMarquee()
                                        )
                                        Text(
                                            text = "${featured.subtitle} • ${formatDuration(featured.durationMs)}",
                                            color = Color.White.copy(alpha = 0.78f),
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(Color.White)
                                                    .clickable { playMedia(featured) }
                                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF111318), modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("تشغيل الآن", color = Color(0xFF111318), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                }
                                            }
                                            if (featured.isVideo) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(Color.White.copy(alpha = 0.18f))
                                                        .clickable { playMedia(featured, forceMvMode = true) }
                                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                                ) {
                                                    Text("🎬 وضع MV", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val recentVideos = allMedia.filter { it.isVideo && !hiddenKeys.contains(it.uniqueKey) }.take(10)
                    if (recentVideos.isNotEmpty() && selectedTab in listOf(0, 1) && searchQuery.isBlank()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("أحدث الفيديوهات", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(recentVideos, key = { "recent_${it.uniqueKey}" }) { video ->
                                        GlassCard(
                                            modifier = Modifier
                                                .width(142.dp)
                                                .height(170.dp),
                                            cornerRadius = 22.dp,
                                            onClick = { playMedia(video) }
                                        ) {
                                            Box(Modifier.fillMaxSize()) {
                                                MediaThumbnailBox(item = video, modifier = Modifier.fillMaxSize(), cornerRadius = 22)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(
                                                            Brush.verticalGradient(
                                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                                                            )
                                                        )
                                                )
                                                Text(
                                                    text = video.title,
                                                    color = Color.White,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(start = 10.dp, end = 42.dp, bottom = 10.dp)
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(8.dp)
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.White),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF111318), modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (selectedTab == 3 && selectedFolder == null) {
                        val visibleMedia = allMedia.filterNot { hiddenKeys.contains(it.uniqueKey) }
                        val folders = visibleMedia.groupBy { it.folderName }
                        items(folders.keys.toList(), key = { "folder_$it" }) { folder ->
                            val count = folders[folder]?.size ?: 0
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 20.dp,
                                onClick = { selectedFolder = folder }
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = SpiderCyan, modifier = Modifier.size(32.dp))
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(folder, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text("$count ملفات", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                                    }
                                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.6f))
                                }
                            }
                        }
                    } else {
                        if (selectedTab == 3 && selectedFolder != null) {
                            item {
                                TextButton(onClick = { selectedFolder = null }) {
                                    Icon(Icons.Rounded.ArrowBackIosNew, contentDescription = null, tint = SpiderCyan)
                                    Spacer(Modifier.width(6.dp))
                                    Text("كل المجلدات / $selectedFolder", color = SpiderCyan)
                                }
                            }
                        }

                        if (filteredMedia.isEmpty()) {
                            item {
                                GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                                    Text(
                                        text = if (selectedTab == 6) "الخزنة فارغة حالياً — اضغط على أيقونة القفل بجانب أي ملف لإخفائه هنا." else "لا توجد ملفات في هذا القسم حالياً.",
                                        color = Color.White.copy(alpha = 0.7f),
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(20.dp)
                                    )
                                }
                            }
                        } else if (isGridView) {
                            val chunked = filteredMedia.chunked(2)
                            items(chunked, key = { row -> row.joinToString("_") { it.uniqueKey } }) { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    rowItems.forEach { media ->
                                        GlassCard(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(185.dp),
                                            cornerRadius = 20.dp,
                                            onClick = { playMedia(media, forceMvMode = selectedTab == 2 && media.isVideo) }
                                        ) {
                                            Box(Modifier.fillMaxSize()) {
                                                MediaThumbnailBox(item = media, modifier = Modifier.fillMaxSize(), cornerRadius = 20)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(
                                                            Brush.verticalGradient(
                                                                listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.85f))
                                                            )
                                                        )
                                                )
                                                Column(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(10.dp)
                                                ) {
                                                    Text(
                                                        text = media.title,
                                                        color = Color.White,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 12.sp,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = formatDuration(media.durationMs),
                                                        color = SpiderCyan,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (rowItems.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            items(filteredMedia, key = { it.uniqueKey }) { media ->
                                val isFav = favorites.contains(media.uniqueKey)
                                val isInVault = hiddenKeys.contains(media.uniqueKey)
                                GlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 18.dp,
                                    fillAlpha = 0.08f,
                                    onClick = { playMedia(media, forceMvMode = selectedTab == 2 && media.isVideo) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        MediaThumbnailBox(
                                            item = media,
                                            modifier = Modifier.size(56.dp),
                                            cornerRadius = 14
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = media.title,
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "${media.subtitle} • ${formatDuration(media.durationMs)}",
                                                color = Color.White.copy(alpha = 0.65f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { favorites = prefs.toggleFavorite(media.uniqueKey) },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                                contentDescription = "مفضلة",
                                                tint = if (isFav) SpiderCrimson else Color.White.copy(alpha = 0.55f),
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (prefs.getVaultPin() == null) {
                                                    showVaultPinDialog = true
                                                } else {
                                                    hiddenKeys = prefs.toggleHidden(media.uniqueKey)
                                                }
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isInVault) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                                contentDescription = "خزنة",
                                                tint = Color.White.copy(alpha = 0.55f),
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // طبقة عزل داكنة سفلية لمنع تداخل النصوص خلف المشغل المصغر وشريط التنقل
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(if (currentItem != null) 165.dp else 95.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF080A0E).copy(alpha = 0.88f),
                                Color(0xFF080A0E).copy(alpha = 0.98f)
                            )
                        )
                    )
            )

            // المشغل المصغر العائم (يدعم الصوت ووضع MV)
            val activeMedia = currentItem
            if (activeMedia != null) {
                val safeDur = duration.coerceAtLeast(1L)
                AudioMiniPlayer(
                    item = activeMedia,
                    isPlaying = isPlaying,
                    progress = currentPos.toFloat() / safeDur,
                    onTogglePlay = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                    onNext = { playAdjacent(1) },
                    onOpenFull = {
                        if (activeMedia.isVideo && !showFullAudio) {
                            showVideoOverlay = true
                        } else {
                            showFullAudio = true
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = 78.dp)
                )
            }

            // شريط التنقل السفلي العائم
            GlassCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .height(58.dp),
                cornerRadius = 29.dp,
                fillAlpha = 0.25f,
                solidBackdrop = true
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val navItems = listOf(
                        Pair(Icons.Rounded.Home, "الرئيسية"),
                        Pair(Icons.Rounded.Movie, "فيديو"),
                        Pair(Icons.Rounded.MusicNote, "موسيقى"),
                        Pair(Icons.Rounded.Folder, "المجلدات")
                    )
                    navItems.forEachIndexed { idx, pair ->
                        val active = selectedTab == idx
                        IconButton(onClick = {
                            selectedTab = idx
                            if (idx != 3) selectedFolder = null
                        }) {
                            Icon(
                                imageVector = pair.first,
                                contentDescription = pair.second,
                                tint = if (active) SpiderCrimson else Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(if (active) 28.dp else 24.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showVaultPinDialog) {
        PinVaultDialog(
            existingPin = prefs.getVaultPin(),
            onPinSuccess = { enteredPin ->
                if (prefs.getVaultPin() == null) {
                    prefs.setVaultPin(enteredPin)
                }
                isVaultUnlocked = true
                selectedTab = 6
                showVaultPinDialog = false
            },
            onDismiss = { showVaultPinDialog = false }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            containerColor = Color(0xFF181C28),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("محرك ثيمات SpiderPlay 🎨", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "المعمارية جاهزة لتبديل تصميم وترتيب التطبيق بالكامل في التحديثات القادمة:",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                    SpiderLayoutTheme.entries.forEach { theme ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 14.dp,
                            onClick = { showThemeDialog = false }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(theme.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = theme.badge,
                                    color = if (theme == SpiderLayoutTheme.VISION_GLASS) SpiderCyan else Color.White.copy(alpha = 0.5f),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("تمام", color = SpiderCrimson, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
