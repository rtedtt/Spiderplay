package com.rtedtt.spiderplay

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.AudioManager
import android.net.Uri
import android.util.Rational
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max

// ───────────────────────── أدوات مشتركة ─────────────────────────

enum class PicturePreset(val label: String) {
    STANDARD("قياسي"), CINEMA("سينما"), VIVID("حيوي"), BW("أبيض وأسود");

    fun paint(): Paint? {
        val cm = ColorMatrix()
        when (this) {
            STANDARD -> return null
            BW -> cm.setSaturation(0f)
            VIVID -> {
                cm.setSaturation(1.55f)
                val c = 1.12f; val t = (1f - c) * 127.5f
                cm.postConcat(ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)))
            }
            CINEMA -> {
                cm.setSaturation(0.88f)
                val c = 1.18f; val t = (1f - c) * 127.5f
                cm.postConcat(ColorMatrix(floatArrayOf(c * 1.05f, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c * 0.92f, 0f, t, 0f, 0f, 0f, 1f, 0f)))
            }
        }
        return Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
    }
}

val SubtitleColors = listOf(Color.White, Color(0xFFFFEB3B), Color(0xFF4DD0E1), Color(0xFF69F0AE))

@Composable
fun MediaThumbnailBox(item: MediaItemModel, modifier: Modifier = Modifier, cornerRadius: Int = 16) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius.dp)
    Box(
        modifier = modifier.clip(shape).background(
            Brush.linearGradient(listOf(LocalSpider.current.primary.copy(alpha = 0.35f), Color(0xFF232836)))
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (item.isVideo) Icons.Rounded.Movie else Icons.Rounded.MusicNote, null,
            tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(26.dp)
        )
        val model: Any? = when {
            item.customCoverPath != null -> File(item.customCoverPath)
            item.isVideo -> item.uri
            else -> item.albumArtUri
        }
        if (model != null) {
            val request = remember(model) {
                ImageRequest.Builder(context).data(model).size(200, 200).build()
            }
            AsyncImage(
                model = request, contentDescription = item.title,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun VerticalHud(value: Float, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    val primary = LocalSpider.current.primary
    GlassCard(modifier.width(46.dp).height(190.dp), cornerRadius = 23.dp, fillAlpha = 0.25f) {
        Column(Modifier.fillMaxSize().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).width(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(value.coerceIn(0f, 1f)).background(primary))
            }
            Spacer(Modifier.height(8.dp))
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun ToolPill(label: String, selected: Boolean = false, onClick: () -> Unit) = GlassCategoryPill(label, selected, onClick)

private fun androidx.media3.common.Tracks.Group.labelFor(i: Int): String {
    val f = getTrackFormat(i)
    val lang = f.language?.takeIf { it != "und" }?.let { java.util.Locale(it).displayLanguage }
    val base = f.label ?: lang ?: "مسار ${i + 1}"
    val extra = if (type == C.TRACK_TYPE_AUDIO && f.channelCount > 0) " • ${f.channelCount}ch" else ""
    return base + extra
}

// ───────────────────────── مشغل الفيديو الكامل ─────────────────────────

@OptIn(UnstableApi::class)
@Composable
fun FullScreenVideoPlayer(
    exoPlayer: ExoPlayer,
    item: MediaItemModel,
    prefs: SpiderPrefsManager,
    isPlaying: Boolean,
    currentPos: Long,
    duration: Long,
    speed: Float,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSwitchToAudioOrMv: (Boolean) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onShowInfo: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val spider = LocalSpider.current

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isNightMode by remember { mutableStateOf(false) }
    var isMirrored by remember { mutableStateOf(false) }
    var preset by remember { mutableStateOf(PicturePreset.STANDARD) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var gestureBanner by remember { mutableStateOf<String?>(null) }
    var loopPointA by remember { mutableStateOf<Long?>(null) }
    var loopPointB by remember { mutableStateOf<Long?>(null) }
    var videoScale by remember { mutableFloatStateOf(1f) }
    var videoOffset by remember { mutableStateOf(Offset.Zero) }
    var isHold2x by remember { mutableStateOf(false) }

    // HUD سطوع/صوت
    var hudKind by remember { mutableIntStateOf(0) }   // 1 سطوع، 2 صوت
    var hudValue by remember { mutableFloatStateOf(0f) }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    // نوافذ فرعية
    var showBookmarks by remember { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var showSubStyle by remember { mutableStateOf(false) }
    var bookmarks by remember(item.uniqueKey) { mutableStateOf(prefs.getBookmarks(item.uniqueKey)) }

    // ── ملء الشاشة الغامر ──
    DisposableEffect(Unit) {
        val win = activity?.window
        val ctrl = win?.let { WindowInsetsControllerCompat(it, it.decorView) }
        if (win != null) WindowCompat.setDecorFitsSystemWindows(win, false)
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            ctrl?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // ── اتجاه الشاشة الذكي ──
    var videoSize by remember { mutableStateOf(exoPlayer.videoSize) }
    var tracks by remember { mutableStateOf(exoPlayer.currentTracks) }
    DisposableEffect(exoPlayer) {
        val l = object : Player.Listener {
            override fun onVideoSizeChanged(v: VideoSize) { videoSize = v }
            override fun onTracksChanged(t: Tracks) { tracks = t }
        }
        exoPlayer.addListener(l)
        onDispose { exoPlayer.removeListener(l) }
    }
    var manualOrientation by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(videoSize, manualOrientation) {
        val target = manualOrientation ?: if (videoSize.width > 0 && videoSize.height > 0) {
            if (videoSize.height > videoSize.width) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else null
        if (target != null) activity?.requestedOrientation = target
    }

    // ── الترجمة الخارجية ──
    var cues by remember(item.uniqueKey) { mutableStateOf<List<SubCue>>(emptyList()) }
    var subDelayMs by remember(item.uniqueKey) { mutableLongStateOf(0L) }
    var subSize by remember { mutableIntStateOf(prefs.getInt("sub_size", 20)) }
    var subColorIdx by remember { mutableIntStateOf(prefs.getInt("sub_color", 0)) }
    var subBgPct by remember { mutableIntStateOf(prefs.getInt("sub_bg", 55)) }

    suspend fun loadCuesFrom(text: String?) {
        cues = if (text.isNullOrBlank()) emptyList() else withContext(Dispatchers.Default) { parseSubtitles(text) }
    }
    LaunchedEffect(item.uniqueKey) {
        val link = prefs.getLink("sub", item.uniqueKey)
        val text = if (link != null) readUriText(context, Uri.parse(link))
        else withContext(Dispatchers.IO) { readSiblingText(item, listOf("srt", "vtt")) }
        loadCuesFrom(text)
        if (cues.isNotEmpty()) gestureBanner = "📝 تم تحميل ترجمة (${cues.size} سطر)"
    }
    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            prefs.setLink("sub", item.uniqueKey, uri.toString())
            scope.launch {
                loadCuesFrom(readUriText(context, uri))
                gestureBanner = if (cues.isEmpty()) "⚠️ ملف الترجمة غير صالح" else "📝 تم تحميل الترجمة"
            }
        }
    }

    // ── معاينة الشريط + هالة السينما ──
    val grabber = remember(item.uniqueKey) { FrameGrabber(context, item.uri) }
    DisposableEffect(grabber) { onDispose { grabber.release() } }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var rootWidthPx by remember { mutableIntStateOf(0) }
    val safeDuration = duration.coerceAtLeast(1L)
    LaunchedEffect(dragging, dragFraction) {
        if (dragging) {
            delay(60)
            previewBmp = grabber.frameAt((dragFraction * safeDuration).toLong())
        } else previewBmp = null
    }
    var glowColor by remember(item.uniqueKey) { mutableStateOf(paletteForItem(item).primaryGlow) }
    val animGlow by animateColorAsState(glowColor, tween(900), label = "cinemaGlow")
    LaunchedEffect(item.uniqueKey, currentPos / 8000L, isPlaying) {
        if (!spider.saver && isPlaying) {
            grabber.frameAt(currentPos, 32)?.let { glowColor = averageColor(it) }
        }
    }

    LaunchedEffect(currentPos, loopPointA, loopPointB) {
        val a = loopPointA; val b = loopPointB
        if (a != null && b != null && b > a && currentPos >= b) exoPlayer.seekTo(a)
    }
    LaunchedEffect(gestureBanner) {
        if (gestureBanner != null && !isHold2x) { delay(1100); gestureBanner = null }
    }
    LaunchedEffect(hudKind, hudValue) {
        if (hudKind != 0) { delay(900); hudKind = 0 }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { rootWidthPx = it.width }
            .pointerInput(isLocked) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { offset ->
                        if (!isLocked) {
                            if (offset.x < size.width / 2f) {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000).coerceAtLeast(0))
                                gestureBanner = "⏪ -10 ثواني"
                            } else {
                                exoPlayer.seekTo((exoPlayer.currentPosition + 10_000).coerceAtMost(duration.coerceAtLeast(0)))
                                gestureBanner = "⏩ +10 ثواني"
                            }
                        }
                    },
                    onLongPress = {
                        if (!isLocked) {
                            isHold2x = true
                            exoPlayer.setPlaybackSpeed(2.0f)
                            gestureBanner = "⏩ سرعة 2.0x مؤقتة"
                        }
                    },
                    onPress = {
                        tryAwaitRelease()
                        if (isHold2x) {
                            isHold2x = false
                            exoPlayer.setPlaybackSpeed(speed)
                            gestureBanner = null
                        }
                    }
                )
            }
            .pointerInput(isLocked) {
                if (!isLocked) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val ns = (videoScale * zoom).coerceIn(1f, 4f)
                        videoScale = ns
                        if (ns > 1.02f) {
                            videoOffset += pan
                            gestureBanner = "🔍 تكبير ${(ns * 100).toInt()}%"
                        } else videoOffset = Offset.Zero
                    }
                }
            }
            .pointerInput(isLocked, videoScale) {
                if (!isLocked && videoScale <= 1.02f) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val x = change.position.x
                        val deltaY = -dragAmount.y / size.height
                        if (x < size.width / 2f) {
                            activity?.window?.let { win ->
                                val lp = win.attributes
                                val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                val nb = (cur + deltaY * 1.4f).coerceIn(0.05f, 1.0f)
                                lp.screenBrightness = nb
                                win.attributes = lp
                                hudKind = 1; hudValue = nb
                            }
                        } else {
                            val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val step = if (deltaY > 0.02f) 1 else if (deltaY < -0.02f) -1 else 0
                            if (step != 0) {
                                val nv = (cur + step).coerceIn(0, maxVolume)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0)
                                hudKind = 2; hudValue = nv.toFloat() / maxVolume
                            } else {
                                hudKind = 2; hudValue = cur.toFloat() / maxVolume
                            }
                        }
                    }
                }
            }
    ) {
        // هالة السينما المحيطة
        if (!spider.saver) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.radialGradient(listOf(animGlow.copy(alpha = 0.55f), animGlow.copy(alpha = 0.15f), Color.Transparent))
                )
            )
        }

        AndroidView(
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                    player = exoPlayer
                    useController = false
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = resizeMode
                (view.videoSurfaceView as? TextureView)?.setLayerPaint(preset.paint())
                view.subtitleView?.apply {
                    setStyle(
                        CaptionStyleCompat(
                            SubtitleColors[subColorIdx].toArgb(),
                            Color.Black.copy(alpha = subBgPct / 100f).toArgb(),
                            android.graphics.Color.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_NONE, android.graphics.Color.WHITE, null
                        )
                    )
                    setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subSize.toFloat())
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize().graphicsLayer(
                scaleX = videoScale * (if (isMirrored) -1f else 1f),
                scaleY = videoScale,
                translationX = videoOffset.x,
                translationY = videoOffset.y
            )
        )

        if (isNightMode) Box(Modifier.fillMaxSize().background(Color(0xFFFF8C00).copy(alpha = 0.22f)))

        // الترجمة الخارجية (مع التأخير)
        val cue = remember(cues, currentPos, subDelayMs) {
            val t = currentPos - subDelayMs
            cues.firstOrNull { t >= it.startMs && t <= it.endMs }
        }
        if (cue != null) {
            Text(
                cue.text,
                color = SubtitleColors[subColorIdx], fontSize = subSize.sp, textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (showControls && !isLocked) 190.dp else 44.dp, start = 24.dp, end = 24.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = subBgPct / 100f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        // HUD عمودي زجاجي
        if (hudKind == 1) VerticalHud(hudValue, Icons.Rounded.LightMode, Modifier.align(Alignment.CenterStart).padding(start = 22.dp))
        if (hudKind == 2) VerticalHud(hudValue, Icons.Rounded.VolumeUp, Modifier.align(Alignment.CenterEnd).padding(end = 22.dp))

        if (gestureBanner != null) {
            GlassCard(Modifier.align(Alignment.Center), cornerRadius = 18.dp, fillAlpha = 0.25f) {
                Text(gestureBanner ?: "", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }

        // معاينة الإطار عند السحب
        val pv = previewBmp
        if (dragging && pv != null) {
            val half = with(androidx.compose.ui.platform.LocalDensity.current) { 80.dp.toPx() }
            val padPx = with(androidx.compose.ui.platform.LocalDensity.current) { 26.dp.toPx() }
            val x = (padPx + dragFraction * (rootWidthPx - 2 * padPx) - half).toInt()
                .coerceIn(0, max(0, rootWidthPx - (half * 2).toInt()))
            GlassCard(
                Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(bottom = 178.dp)
                    .offset { IntOffset(x, 0) }.width(160.dp),
                cornerRadius = 14.dp, fillAlpha = 0.3f
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(pv.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(90.dp))
                    Text(formatDuration((dragFraction * safeDuration).toLong()), color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(4.dp))
                }
            }
        }

        // أزرار تخطي المقدمة العائمة
        if (!isLocked && showControls) {
            Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp, top = 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 85).forEach { s ->
                    GlassCard(cornerRadius = 18.dp, fillAlpha = 0.3f, onClick = {
                        exoPlayer.seekTo((exoPlayer.currentPosition + s * 1000L).coerceAtMost(duration.coerceAtLeast(0)))
                        gestureBanner = "⏭ +${s}ث"
                    }) { Text("+${s}s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
                }
            }
        }

        if (isLocked) {
            if (showControls) {
                GlassCard(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp), cornerRadius = 20.dp, onClick = { isLocked = false }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, "فك القفل", tint = spider.primary)
                        Spacer(Modifier.width(6.dp))
                        Text("اضغط لفك القفل", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (showControls) {
            Column(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = 22.dp, fillAlpha = 0.16f) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose) { Icon(Icons.Rounded.ArrowBackIosNew, "رجوع", tint = Color.White) }
                        Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f).basicMarquee())
                        IconButton(onClick = onToggleFavorite) {
                            Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة", tint = if (isFavorite) spider.primary else Color.White)
                        }
                        IconButton(onClick = {
                            val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                            activity?.enterPictureInPictureMode(params)
                        }) { Icon(Icons.Rounded.PictureInPictureAlt, "نافذة عائمة", tint = Color.White) }
                        IconButton(onClick = {
                            val land = (manualOrientation ?: activity?.requestedOrientation) == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE ||
                                (manualOrientation == null && videoSize.width >= videoSize.height)
                            manualOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }) { Icon(Icons.Rounded.ScreenRotation, "تدوير", tint = if (manualOrientation != null) spider.primary else Color.White) }
                    }
                }

                // شريط الأدوات القابل للتمرير
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolPill("🎧 صوت بالخلفية") { onSwitchToAudioOrMv(false) }
                    ToolPill("🎬 وضع MV") { onSwitchToAudioOrMv(true) }
                    ToolPill(if (isNightMode) "🌙 ليلي: شغال" else "🌙 ليلي", isNightMode) { isNightMode = !isNightMode }
                    ToolPill(if (isMirrored) "🪞 معكوس" else "🪞 قلب", isMirrored) { isMirrored = !isMirrored }
                    ToolPill("🎨 ${preset.label}", preset != PicturePreset.STANDARD) {
                        preset = PicturePreset.entries[(preset.ordinal + 1) % PicturePreset.entries.size]
                        gestureBanner = "🎨 ألوان: ${preset.label}"
                    }
                    ToolPill("📸 لقطة") {
                        scope.launch {
                            val r = saveVideoFrame(context, item.uri, exoPlayer.currentPosition)
                            gestureBanner = if (r.isSuccess) "📸 تم الحفظ في Pictures/SpiderPlay" else "⚠️ تعذر حفظ اللقطة"
                        }
                    }
                    ToolPill("🔖 علامات (${bookmarks.size})") { showBookmarks = true }
                    ToolPill("🎞 مسارات") { showTracks = true }
                    ToolPill(if (cues.isNotEmpty()) "📝 ترجمة ✓" else "📝 ترجمة") { subPicker.launch(arrayOf("*/*")) }
                    ToolPill("🔤 تنسيق الترجمة") { showSubStyle = true }
                    ToolPill("ℹ️ معلومات") { onShowInfo() }
                }
            }

            // لوحة التحكم السفلية (LTR ثابت)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                GlassCard(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth(),
                    cornerRadius = 24.dp, fillAlpha = 0.20f
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Slider(
                            value = if (dragging) dragFraction else (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f),
                            onValueChange = { dragging = true; dragFraction = it },
                            onValueChangeFinished = {
                                exoPlayer.seekTo((dragFraction * safeDuration).toLong())
                                dragging = false
                            },
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = spider.primary, inactiveTrackColor = Color.White.copy(alpha = 0.25f))
                        )
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text(formatDuration(if (dragging) (dragFraction * safeDuration).toLong() else currentPos), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                            TextButton(
                                onClick = {
                                    when {
                                        loopPointA == null -> { loopPointA = currentPos; gestureBanner = "🔁 تم تحديد نقطة البداية A" }
                                        loopPointB == null -> { loopPointB = currentPos; gestureBanner = "🔁 تكرار المقطع A-B مفعّل" }
                                        else -> { loopPointA = null; loopPointB = null; gestureBanner = "⏹️ تم إلغاء التكرار" }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                val t = when {
                                    loopPointA != null && loopPointB != null -> "A-B 🔁"
                                    loopPointA != null -> "A -> ?"
                                    else -> "A-B"
                                }
                                Text(t, color = if (loopPointA != null) SpiderCyan else Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(formatDuration(duration), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            IconButton(onClick = { isLocked = true }) { Icon(Icons.Rounded.LockOpen, "قفل", tint = Color.White, modifier = Modifier.size(22.dp)) }
                            TextButton(onClick = {
                                onSpeedChange(when (speed) { 1.0f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2.0f; else -> 1.0f })
                            }) { Text("${speed}x", color = SpiderCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                            IconButton(onClick = onPrevious) { Icon(Icons.Rounded.SkipPrevious, "السابق", tint = Color.White, modifier = Modifier.size(30.dp)) }
                            Box(
                                Modifier.size(54.dp).clip(CircleShape).background(Color.White)
                                    .clickable { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "تشغيل/إيقاف", tint = Color(0xFF111318), modifier = Modifier.size(32.dp))
                            }
                            IconButton(onClick = onNext) { Icon(Icons.Rounded.SkipNext, "التالي", tint = Color.White, modifier = Modifier.size(30.dp)) }
                            IconButton(onClick = {
                                videoScale = 1f; videoOffset = Offset.Zero
                                resizeMode = when (resizeMode) {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            }) { Icon(Icons.Rounded.AspectRatio, "الأبعاد", tint = Color.White, modifier = Modifier.size(22.dp)) }
                        }
                    }
                }
            }
        }
    }

    if (showBookmarks) {
        BookmarksSheet(
            bookmarks = bookmarks, currentPos = currentPos,
            onAdd = { name ->
                bookmarks = (bookmarks + Bookmark(exoPlayer.currentPosition, name)).sortedBy { it.posMs }
                prefs.saveBookmarks(item.uniqueKey, bookmarks)
            },
            onJump = { exoPlayer.seekTo(it.posMs); showBookmarks = false },
            onDelete = { b ->
                bookmarks = bookmarks.filterNot { it == b }
                prefs.saveBookmarks(item.uniqueKey, bookmarks)
            },
            onDismiss = { showBookmarks = false }
        )
    }
    if (showTracks) TrackSelectorDialog(exoPlayer, tracks, onDismiss = { showTracks = false })
    if (showSubStyle) {
        SubtitleStyleSheet(
            size = subSize, colorIdx = subColorIdx, bgPct = subBgPct, delayMs = subDelayMs,
            onSize = { subSize = it; prefs.setInt("sub_size", it) },
            onColor = { subColorIdx = it; prefs.setInt("sub_color", it) },
            onBg = { subBgPct = it; prefs.setInt("sub_bg", it) },
            onDelay = { subDelayMs = it },
            onDismiss = { showSubStyle = false }
        )
    }
}

// ───────────────────────── المشغل المصغر ─────────────────────────

@Composable
fun AudioMiniPlayer(
    item: MediaItemModel,
    isPlaying: Boolean,
    progress: Float,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenFull: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spider = LocalSpider.current
    GlassCard(modifier.fillMaxWidth().height(68.dp), cornerRadius = 22.dp, fillAlpha = 0.25f, solidBackdrop = true, onClick = onOpenFull) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                MediaThumbnailBox(item, Modifier.size(44.dp), 12)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.basicMarquee())
                    Text(if (item.isVideo) "🎬 وضع MV • ${item.subtitle}" else item.subtitle, color = Color.White.copy(alpha = 0.70f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onTogglePlay) {
                            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "تشغيل", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        IconButton(onClick = onNext) { Icon(Icons.Rounded.SkipNext, "التالي", tint = Color.White, modifier = Modifier.size(26.dp)) }
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = spider.primary, trackColor = Color.White.copy(alpha = 0.15f)
                )
            }
        }
    }
}

// ───────────────────────── الكلمات المتزامنة ─────────────────────────

@Composable
fun LyricsView(lines: List<LrcLine>, currentPos: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val primary = LocalSpider.current.primary
    val activeIdx = remember(lines, currentPos) {
        var idx = -1
        for (i in lines.indices) { if (lines[i].timeMs <= currentPos) idx = i else break }
        idx
    }
    val listState = rememberLazyListState()
    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
    }
    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        itemsIndexed(lines) { i, l ->
            val active = i == activeIdx
            val size by animateFloatAsState(if (active) 20f else 15f, tween(250), label = "lyricSize")
            Text(
                l.text.ifBlank { "♪" },
                color = if (active) primary else Color.White.copy(alpha = 0.6f),
                fontSize = size.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { onSeek(l.timeMs) }.padding(vertical = 7.dp, horizontal = 14.dp)
            )
        }
    }
}

// ───────────────────────── مشغل الصوت الكامل ─────────────────────────

@OptIn(UnstableApi::class)
@Composable
fun FullScreenAudioPlayer(
    exoPlayer: ExoPlayer,
    item: MediaItemModel,
    prefs: SpiderPrefsManager,
    isPlaying: Boolean,
    currentPos: Long,
    duration: Long,
    speed: Float,
    isFavorite: Boolean,
    isMvVideoVisible: Boolean,
    sleepRemainingMin: Int?,
    onToggleMvVideo: () -> Unit,
    onExpandFullVideo: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditTags: () -> Unit,
    onTrim: () -> Unit,
    onDriveMode: () -> Unit,
    onShowInfo: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spider = LocalSpider.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val palette = remember(item.uniqueKey) { paletteForItem(item) }
    val accent = spider.primary

    var shuffle by remember { mutableStateOf(exoPlayer.shuffleModeEnabled) }
    var repeat by remember { mutableIntStateOf(exoPlayer.repeatMode) }
    DisposableEffect(exoPlayer) {
        val l = object : Player.Listener {
            override fun onShuffleModeEnabledChanged(e: Boolean) { shuffle = e }
            override fun onRepeatModeChanged(m: Int) { repeat = m }
        }
        exoPlayer.addListener(l)
        onDispose { exoPlayer.removeListener(l) }
    }

    // الكلمات
    var lyrics by remember(item.uniqueKey) { mutableStateOf<List<LrcLine>>(emptyList()) }
    var showLyrics by remember(item.uniqueKey) { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    suspend fun setLyrics(text: String?) {
        lyrics = if (text.isNullOrBlank()) emptyList() else withContext(Dispatchers.Default) { parseLrc(text) }
    }
    LaunchedEffect(item.uniqueKey) {
        val link = prefs.getLink("lrc", item.uniqueKey)
        val text = if (link != null) readUriText(context, Uri.parse(link))
        else withContext(Dispatchers.IO) { readSiblingText(item, listOf("lrc")) }
        setLyrics(text)
    }
    val lrcPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            prefs.setLink("lrc", item.uniqueKey, uri.toString())
            scope.launch { setLyrics(readUriText(context, uri)); showLyrics = true }
        }
    }

    val autoSpin = rememberPhase(isPlaying, 12000)
    val halo = rememberPhase(isPlaying, 1600)
    var manualScratch by remember { mutableFloatStateOf(0f) }
    var isScratching by remember { mutableStateOf(false) }
    val safeDuration = duration.coerceAtLeast(1L)

    @Composable
    fun ShuffleRepeatButtons(size: Int) {
        IconButton(onClick = { exoPlayer.shuffleModeEnabled = !exoPlayer.shuffleModeEnabled }) {
            Icon(Icons.Rounded.Shuffle, "عشوائي", tint = if (shuffle) accent else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(size.dp))
        }
    }
    @Composable
    fun RepeatButton(size: Int) {
        IconButton(onClick = {
            exoPlayer.repeatMode = when (exoPlayer.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }) {
            Icon(
                if (repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "تكرار",
                tint = if (repeat == Player.REPEAT_MODE_OFF) Color.White.copy(alpha = 0.7f) else accent, modifier = Modifier.size(size.dp)
            )
        }
    }

    ThemedBackground(palette.primaryGlow, palette.secondaryGlow) {
        if (isLandscape) {
            Row(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    var lastTouchAngle by remember { mutableFloatStateOf(0f) }
                    Box(
                        Modifier.size(250.dp).pointerInput(duration) {
                            detectDragGestures(
                                onDragStart = { o ->
                                    isScratching = true
                                    lastTouchAngle = atan2(o.y - size.height / 2f, o.x - size.width / 2f)
                                },
                                onDragEnd = { isScratching = false },
                                onDragCancel = { isScratching = false },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val ang = atan2(change.position.y - size.height / 2f, change.position.x - size.width / 2f)
                                    var d = ang - lastTouchAngle
                                    if (d > PI) d -= (2 * PI).toFloat()
                                    if (d < -PI) d += (2 * PI).toFloat()
                                    lastTouchAngle = ang
                                    manualScratch += Math.toDegrees(d.toDouble()).toFloat()
                                    val seekDelta = ((d / (2f * PI.toFloat())) * 30_000f).toLong()
                                    exoPlayer.seekTo((exoPlayer.currentPosition + seekDelta).coerceIn(0L, duration.coerceAtLeast(1L)))
                                }
                            )
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        val rot = (if (isPlaying && !isScratching) autoSpin.value * 360f else 0f) + manualScratch
                        Canvas(Modifier.fillMaxSize().rotate(rot)) {
                            drawCircle(Brush.radialGradient(listOf(Color(0xFF1A1D24), Color(0xFF090A0E), Color(0xFF1E222B))))
                            listOf(0.88f, 0.78f, 0.68f, 0.58f).forEach {
                                drawCircle(Color.White.copy(alpha = 0.08f), size.minDimension / 2f * it, style = Stroke(1.5.dp.toPx()))
                            }
                        }
                        MediaThumbnailBox(item, Modifier.size(110.dp).rotate(rot).clip(CircleShape).border(2.dp, palette.primaryGlow, CircleShape), 55)
                        Box(Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF0B0D13)).border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape))
                    }
                    Text("💿 لفّ الأسطوانة بإصبعك للتقديم والترجيع", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomCenter))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "تصغير", tint = Color.White, modifier = Modifier.size(30.dp)) }
                        Row {
                            IconButton(onClick = onToggleFavorite) { Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة", tint = if (isFavorite) accent else Color.White) }
                            IconButton(onClick = onOpenQueue) { Icon(Icons.Rounded.QueueMusic, "القائمة", tint = Color.White) }
                            IconButton(onClick = onOpenEqualizer) { Icon(Icons.Rounded.GraphicEq, "معادل", tint = SpiderCyan) }
                        }
                    }
                    Column {
                        Text(item.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.basicMarquee())
                        Text(item.subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        GlassCard(cornerRadius = 22.dp, fillAlpha = 0.14f) {
                            Column(Modifier.padding(14.dp)) {
                                Slider(
                                    value = (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f),
                                    onValueChange = { exoPlayer.seekTo((it * safeDuration).toLong()) },
                                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = accent)
                                )
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                    Text(formatDuration(duration), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                                    ShuffleRepeatButtons(22)
                                    IconButton(onClick = onPrevious) { Icon(Icons.Rounded.SkipPrevious, "السابق", tint = Color.White, modifier = Modifier.size(32.dp)) }
                                    Box(
                                        Modifier.size(56.dp).clip(CircleShape).background(Color.White).clickable { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                                        contentAlignment = Alignment.Center
                                    ) { Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "تشغيل", tint = Color(0xFF111318), modifier = Modifier.size(32.dp)) }
                                    IconButton(onClick = onNext) { Icon(Icons.Rounded.SkipNext, "التالي", tint = Color.White, modifier = Modifier.size(32.dp)) }
                                    RepeatButton(22)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "تصغير", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (item.isVideo) "مشغل MV الهجين" else "قيد التشغيل الآن", color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        if (sleepRemainingMin != null) Text("💤 إيقاف بعد $sleepRemainingMin د", color = SpiderCyan, fontSize = 11.sp)
                    }
                    Box {
                        IconButton(onClick = { moreMenu = true }) { Icon(Icons.Rounded.MoreVert, "المزيد", tint = Color.White) }
                        DropdownMenu(moreMenu, { moreMenu = false }, containerColor = Color(0xFF1A1E2B)) {
                            DropdownMenuItem(text = { Text("إضافة لقائمة تشغيل", color = Color.White) }, onClick = { moreMenu = false; onAddToPlaylist() })
                            DropdownMenuItem(text = { Text("تعديل الوسوم والغلاف", color = Color.White) }, onClick = { moreMenu = false; onEditTags() })
                            DropdownMenuItem(text = { Text("قص / نغمة رنين ✂️", color = Color.White) }, onClick = { moreMenu = false; onTrim() })
                            DropdownMenuItem(text = { Text("تحميل ملف كلمات .lrc", color = Color.White) }, onClick = { moreMenu = false; lrcPicker.launch(arrayOf("*/*")) })
                            DropdownMenuItem(text = { Text("معلومات الملف", color = Color.White) }, onClick = { moreMenu = false; onShowInfo() })
                            DropdownMenuItem(text = { Text("🚗 وضع القيادة", color = Color.White) }, onClick = { moreMenu = false; onDriveMode() })
                        }
                    }
                }

                if (item.isVideo) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlassCategoryPill("🎬 فيديو MV", isMvVideoVisible) { if (!isMvVideoVisible) onToggleMvVideo() }
                        GlassCategoryPill("🎧 صوت فقط", !isMvVideoVisible) { if (isMvVideoVisible) onToggleMvVideo() }
                        GlassCategoryPill("⛶ فيديو كامل", false, onExpandFullVideo)
                    }
                }

                // الغلاف / MV / الكلمات
                val showMv = item.isVideo && isMvVideoVisible
                Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                    if (!spider.saver && spider.theme != SpiderLayoutTheme.CINEMA_DARK) {
                        Box(
                            Modifier.size(300.dp)
                                .graphicsLayer { val s = if (isPlaying) 0.96f + 0.1f * kotlin.math.abs(kotlin.math.sin(halo.value * 2 * PI.toFloat() / 2f)) else 1f; scaleX = s; scaleY = s }
                                .clip(RoundedCornerShape(34.dp))
                                .background(Brush.radialGradient(listOf(palette.primaryGlow.copy(alpha = 0.35f), Color.Transparent)))
                        )
                    }
                    GlassCard(
                        if (showMv || showLyrics) Modifier.fillMaxWidth().height(285.dp) else Modifier.size(265.dp),
                        cornerRadius = 28.dp, fillAlpha = 0.16f
                    ) {
                        when {
                            showLyrics && lyrics.isNotEmpty() -> LyricsView(lyrics, currentPos, { exoPlayer.seekTo(it) }, Modifier.fillMaxSize())
                            showLyrics -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(20.dp)) {
                                    Text("لا توجد كلمات متزامنة لهذا المقطع", color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                    Spacer(Modifier.height(6.dp))
                                    Text("ضع ملف .lrc بنفس اسم الأغنية أو اختره يدوياً", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, textAlign = TextAlign.Center)
                                    Spacer(Modifier.height(10.dp))
                                    Button(onClick = { lrcPicker.launch(arrayOf("*/*")) }, colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("اختيار ملف .lrc", color = Color.White) }
                                }
                            }
                            showMv -> AndroidView(
                                factory = { ctx ->
                                    (LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                                        player = exoPlayer; useController = false
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    }
                                },
                                update = { it.player = exoPlayer },
                                onRelease = { it.player = null },
                                modifier = Modifier.fillMaxSize()
                            )
                            else -> MediaThumbnailBox(item, Modifier.fillMaxSize(), 28)
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(horizontal = 12.dp).basicMarquee())
                    Text(item.subtitle, color = Color.White.copy(alpha = 0.72f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                // الأدوات
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                    IconButton(onClick = onToggleFavorite) { Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة", tint = if (isFavorite) accent else Color.White.copy(alpha = 0.85f)) }
                    IconButton(onClick = { showLyrics = !showLyrics }) { Icon(Icons.Rounded.Lyrics, "كلمات", tint = if (showLyrics) accent else Color.White.copy(alpha = 0.85f)) }
                    IconButton(onClick = onOpenQueue) { Icon(Icons.Rounded.QueueMusic, "التالي في القائمة", tint = Color.White.copy(alpha = 0.85f)) }
                    IconButton(onClick = onOpenEqualizer) { Icon(Icons.Rounded.GraphicEq, "معادل", tint = SpiderCyan) }
                    IconButton(onClick = onOpenSleepTimer) { Icon(Icons.Rounded.Timer, "مؤقت النوم", tint = if (sleepRemainingMin != null) accent else Color.White.copy(alpha = 0.85f)) }
                    TextButton(onClick = { onSpeedChange(if (speed == 1.0f) 1.25f else if (speed == 1.25f) 1.5f else 1.0f) }) { Text("${speed}x", color = SpiderCyan, fontWeight = FontWeight.Bold) }
                }

                // المصوّر الحي (أو عدّادات VU في الاستوديو الكلاسيكي)
                if (spider.theme == SpiderLayoutTheme.CLASSIC_VINYL) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VuMeter(isPlaying, Modifier.size(width = 150.dp, height = 70.dp), 1)
                        VuMeter(isPlaying, Modifier.size(width = 150.dp, height = 70.dp), 5)
                    }
                } else {
                    LiveVisualizer(isPlaying, Modifier.fillMaxWidth().height(46.dp))
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 28.dp, fillAlpha = 0.16f) {
                        Column(Modifier.padding(18.dp)) {
                            Slider(
                                value = (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f),
                                onValueChange = { exoPlayer.seekTo((it * safeDuration).toLong()) },
                                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = 0.25f))
                            )
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                                Text(formatDuration(duration), color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                                ShuffleRepeatButtons(22)
                                IconButton(onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000).coerceAtLeast(0)) }) {
                                    Icon(Icons.Rounded.Replay10, "-10", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(26.dp))
                                }
                                IconButton(onClick = onPrevious) { Icon(Icons.Rounded.SkipPrevious, "السابق", tint = Color.White, modifier = Modifier.size(36.dp)) }
                                Box(
                                    Modifier.size(66.dp).clip(CircleShape).background(Color.White).clickable { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                                    contentAlignment = Alignment.Center
                                ) { Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "تشغيل", tint = Color(0xFF111318), modifier = Modifier.size(36.dp)) }
                                IconButton(onClick = onNext) { Icon(Icons.Rounded.SkipNext, "التالي", tint = Color.White, modifier = Modifier.size(36.dp)) }
                                IconButton(onClick = { exoPlayer.seekTo((exoPlayer.currentPosition + 10_000).coerceAtMost(safeDuration)) }) {
                                    Icon(Icons.Rounded.Forward10, "+10", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(26.dp))
                                }
                                RepeatButton(22)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── وضع القيادة ─────────────────────────

@Composable
fun DriveModeScreen(
    item: MediaItemModel?,
    isPlaying: Boolean,
    currentPos: Long,
    duration: Long,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onVoice: () -> Unit,
    onClose: () -> Unit
) {
    val accent = LocalSpider.current.primary
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("🚗 وضع القيادة", color = Color(0xFFFFEB3B), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0xFF2A2A2A)).clickable { onClose() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "خروج", tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(item?.title ?: "اختر ملفاً للتشغيل", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Text(item?.subtitle ?: "", color = Color(0xFFFFEB3B), fontSize = 20.sp, maxLines = 1)
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { (currentPos.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape), color = accent, trackColor = Color(0xFF333333)
                )
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) {
                    Text(formatDuration(currentPos), color = Color.White, fontSize = 16.sp)
                    Text(formatDuration(duration), color = Color.White, fontSize = 16.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                Box(Modifier.size(100.dp).clip(CircleShape).background(Color(0xFF2A2A2A)).clickable { onPrevious() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.SkipPrevious, "السابق", tint = Color.White, modifier = Modifier.size(64.dp))
                }
                Box(Modifier.size(150.dp).clip(CircleShape).background(accent).clickable { onTogglePlay() }, contentAlignment = Alignment.Center) {
                    Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "تشغيل", tint = Color.White, modifier = Modifier.size(96.dp))
                }
                Box(Modifier.size(100.dp).clip(CircleShape).background(Color(0xFF2A2A2A)).clickable { onNext() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.SkipNext, "التالي", tint = Color.White, modifier = Modifier.size(64.dp))
                }
            }
            Box(
                Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(42.dp)).background(Color(0xFFFFEB3B)).clickable { onVoice() },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Mic, null, tint = Color.Black, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("بحث صوتي", color = Color.Black, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
