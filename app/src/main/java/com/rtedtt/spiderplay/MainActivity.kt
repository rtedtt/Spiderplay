package com.rtedtt.spiderplay

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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

@Composable
fun SpiderPlayApp(onVideoStateChanged: (Boolean) -> Unit) {
    val context = LocalContext.current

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
    var selectedTab by remember { mutableIntStateOf(0) } // 0: الكل, 1: فيديو, 2: موسيقى, 3: المجلدات
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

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

    var currentItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var showVideoOverlay by remember { mutableStateOf(false) }
    var showFullAudio by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPos by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

    LaunchedEffect(showVideoOverlay, isPlaying) {
        onVideoStateChanged(showVideoOverlay && isPlaying)
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            isPlaying = exoPlayer.isPlaying
            currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            duration = exoPlayer.duration.coerceAtLeast(0L)
            delay(400)
        }
    }

    fun playMedia(item: MediaItemModel) {
        currentItem = item
        exoPlayer.setMediaItem(MediaItem.fromUri(item.uri))
        exoPlayer.prepare()
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.play()
        if (item.isVideo) {
            showVideoOverlay = true
            showFullAudio = false
        } else {
            showVideoOverlay = false
        }
    }

    val filteredMedia = remember(allMedia, selectedTab, selectedFolder, searchQuery) {
        allMedia.filter { item ->
            val matchesTab = when (selectedTab) {
                1 -> item.isVideo
                2 -> !item.isVideo
                3 -> selectedFolder == null || item.folderName == selectedFolder
                else -> true
            }
            val matchesSearch = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.subtitle.contains(searchQuery, ignoreCase = true)
            matchesTab && matchesSearch
        }
    }

    fun playAdjacent(step: Int) {
        val current = currentItem ?: return
        val list = filteredMedia.ifEmpty { allMedia }
        val idx = list.indexOfFirst { it.id == current.id && it.isVideo == current.isVideo }
        if (idx != -1 && list.isNotEmpty()) {
            val nextIdx = (idx + step + list.size) % list.size
            playMedia(list[nextIdx])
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
            onSpeedChange = {
                playbackSpeed = it
                exoPlayer.setPlaybackSpeed(it)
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
            onSpeedChange = {
                playbackSpeed = it
                exoPlayer.setPlaybackSpeed(it)
            },
            onNext = { playAdjacent(1) },
            onPrevious = { playAdjacent(-1) },
            onClose = { showFullAudio = false }
        )
        return
    }

    GlassAmbientBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (currentItem != null && !currentItem!!.isVideo) 165.dp else 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. شريط البحث العلوي مع شعار SpiderPlay
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassCard(
                            modifier = Modifier.size(52.dp),
                            cornerRadius = 26.dp,
                            fillAlpha = 0.14f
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
                    }
                }

                // 2. أزرار التبويب الزجاجية العائمة
                item {
                    val tabs = listOf("الكل", "فيديو", "موسيقى", "المجلدات")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(tabs.size) { index ->
                            GlassCategoryPill(
                                label = tabs[index],
                                selected = selectedTab == index,
                                onClick = {
                                    selectedTab = index
                                    if (index != 3) selectedFolder = null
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
                                Text(
                                    text = "إذن الوصول للملفات",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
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
                    // 3. الكارت الرئيسي الكبير (Hero Card) مثل تصميم الصورة
                    val featured = currentItem ?: filteredMedia.firstOrNull()
                    if (featured != null && selectedTab != 3) {
                        item {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp),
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
                                                        Color.Black.copy(alpha = 0.15f),
                                                        Color.Black.copy(alpha = 0.82f)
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
                                                .background(SpiderCrimson.copy(alpha = 0.85f))
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = if (featured.isVideo) "🔥 فيديو مميز" else "🎵 مقطع مميز",
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = featured.title,
                                            color = Color.White,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${featured.subtitle} • ${formatDuration(featured.durationMs)}",
                                            color = Color.White.copy(alpha = 0.75f),
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(Color.White)
                                                    .clickable { playMedia(featured) }
                                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        Icons.Rounded.PlayArrow,
                                                        contentDescription = null,
                                                        tint = Color(0xFF111318),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = "تشغيل الآن",
                                                        color = Color(0xFF111318),
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. شريط الكروت الأفقية (أحدث الفيديوهات)
                    val recentVideos = remember(allMedia) { allMedia.filter { it.isVideo }.take(10) }
                    if (recentVideos.isNotEmpty() && selectedTab in listOf(0, 1) && searchQuery.isBlank()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "أحدث الفيديوهات",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(recentVideos) { video ->
                                        GlassCard(
                                            modifier = Modifier
                                                .width(145.dp)
                                                .height(175.dp),
                                            cornerRadius = 22.dp,
                                            onClick = { playMedia(video) }
                                        ) {
                                            Box(Modifier.fillMaxSize()) {
                                                MediaThumbnailBox(
                                                    item = video,
                                                    modifier = Modifier.fillMaxSize(),
                                                    cornerRadius = 22
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(
                                                            Brush.verticalGradient(
                                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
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
                                                        .padding(start = 10.dp, end = 44.dp, bottom = 10.dp)
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(8.dp)
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.White),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.PlayArrow,
                                                        contentDescription = null,
                                                        tint = Color(0xFF111318),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5. عرض المجلدات أو قائمة الملفات
                    if (selectedTab == 3 && selectedFolder == null) {
                        val folders = allMedia.groupBy { it.folderName }
                        items(folders.keys.toList()) { folder ->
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
                                    Icon(
                                        Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = SpiderCyan,
                                        modifier = Modifier.size(32.dp)
                                    )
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
                                    Icon(Icons.Rounded.ArrowBack, contentDescription = null, tint = SpiderCyan)
                                    Spacer(Modifier.width(6.dp))
                                    Text("كل المجلدات / $selectedFolder", color = SpiderCyan)
                                }
                            }
                        }
                        items(filteredMedia, key = { "${it.isVideo}_${it.id}" }) { media ->
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 18.dp,
                                fillAlpha = 0.08f,
                                onClick = { playMedia(media) }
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
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "تشغيل",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // المشغل المصغر العائم للصوتيات
            val activeAudio = currentItem
            if (activeAudio != null && !activeAudio.isVideo) {
                val safeDur = duration.coerceAtLeast(1L)
                AudioMiniPlayer(
                    item = activeAudio,
                    isPlaying = isPlaying,
                    progress = currentPos.toFloat() / safeDur,
                    onTogglePlay = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                    onNext = { playAdjacent(1) },
                    onOpenFull = { showFullAudio = true },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = 78.dp)
                )
            }

            // شريط التنقل السفلي الزجاجي العائم
            GlassCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .height(58.dp),
                cornerRadius = 29.dp,
                fillAlpha = 0.18f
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
                                tint = if (active) SpiderCrimson else Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(if (active) 28.dp else 24.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
