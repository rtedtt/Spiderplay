@file:kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontFamily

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
    onMinimize: () -> Unit = {},
    onShare: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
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
    var showTools by remember { mutableStateOf(false) }
    val tapSkipMs = remember { prefs.getInt("double_tap_sec", 10) * 1000L }
    var interactionTick by remember { mutableIntStateOf(0) }
    fun touch() { interactionTick++ }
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
    var manualOrientation by remember { mutableStateOf<Int?>(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) }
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
    // ── أزرار الشريط السفلي القابلة للتخصيص (أهم 4 من الإعدادات) ──
    val isLandNow = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val barIds = remember { (prefs.getString("bar_buttons", "rotate,lock,speed,audio") ?: "").split(",").filter { it.isNotBlank() }.take(4) }
    val allActs = listOf(
        BarAct("rotate", Icons.Rounded.ScreenRotation, if (isLandNow) "عمودي" else "أفقي", isLandNow) {
            manualOrientation = if (isLandNow) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            gestureBanner = if (isLandNow) "📱 وضع عمودي" else "🖥 وضع أفقي"
        },
        BarAct("lock", Icons.Rounded.LockOpen, "قفل", false) { isLocked = true },
        BarAct("speed", Icons.Rounded.Speed, "${speed}x", speed != 1.0f) {
            onSpeedChange(when (speed) { 1.0f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2.0f; else -> 1.0f })
        },
        BarAct("audio", Icons.Rounded.Headphones, "كموسيقى", false) { onSwitchToAudioOrMv(false) },
        BarAct("mv", Icons.Rounded.MusicVideo, "وضع MV", false) { onSwitchToAudioOrMv(true) },
        BarAct("night", Icons.Rounded.NightsStay, "ليلي", isNightMode) { isNightMode = !isNightMode },
        BarAct("mirror", Icons.Rounded.Flip, "قلب", isMirrored) { isMirrored = !isMirrored },
        BarAct("aspect", Icons.Rounded.AspectRatio, "أبعاد", resizeMode != AspectRatioFrameLayout.RESIZE_MODE_FIT) {
            videoScale = 1f; videoOffset = Offset.Zero
            resizeMode = when (resizeMode) {
                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        },
        BarAct("pip", Icons.Rounded.PictureInPictureAlt, "نافذة", false) {
            activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        },
        BarAct("shot", Icons.Rounded.PhotoCamera, "لقطة", false) {
            scope.launch {
                val r = saveVideoFrame(context, item.uri, exoPlayer.currentPosition)
                gestureBanner = if (r.isSuccess) "📸 تم الحفظ في Pictures/SpiderPlay" else "⚠️ تعذر حفظ اللقطة"
            }
        }
    )
    val chosenActs = barIds.mapNotNull { id -> allActs.firstOrNull { it.id == id } }

    // إخفاء تلقائي نظيف لأشرطة التحكم (المدة من الإعدادات؛ 0 = لا تختفي)
    val hideSec = remember { prefs.getInt("ctrl_hide_sec", 4) }
    LaunchedEffect(showControls, isPlaying, dragging, showTools, interactionTick) {
        if (showControls && isPlaying && !dragging && !showTools && hideSec > 0) {
            delay(hideSec * 1000L)
            showControls = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { rootWidthPx = it.width }
            .pointerInput(isLocked) {
                detectTapGestures(
                    onTap = { showControls = !showControls; interactionTick++ },
                    onDoubleTap = { offset ->
                        if (!isLocked) {
                            if (offset.x < size.width / 2f) {
                                exoPlayer.seekTo((exoPlayer.currentPosition - tapSkipMs).coerceAtLeast(0))
                                gestureBanner = "⏪ -${tapSkipMs / 1000} ثواني"
                            } else {
                                exoPlayer.seekTo((exoPlayer.currentPosition + tapSkipMs).coerceAtMost(duration.coerceAtLeast(0)))
                                gestureBanner = "⏩ +${tapSkipMs / 1000} ثواني"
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
                    val edge = 24.dp.toPx()
                    var edgeStart = false
                    var minimizeStart = false
                    var minimizeAcc = 0f
                    detectDragGestures(
                        onDragStart = { o ->
                            edgeStart = o.y < edge || o.y > size.height - edge
                            // السحب لأسفل من شريط الجزء العلوي = تصغير للمشغل المصغر
                            minimizeStart = !edgeStart && o.y < size.height * 0.16f
                            minimizeAcc = 0f
                        },
                        onDragEnd = { if (minimizeStart && minimizeAcc > 180f) onMinimize(); edgeStart = false; minimizeStart = false },
                        onDragCancel = { edgeStart = false; minimizeStart = false }
                    ) { change, dragAmount ->
                        if (edgeStart) return@detectDragGestures   // اترك حواف النظام (Android 16) تعمل بحرية
                        if (minimizeStart) { change.consume(); minimizeAcc += dragAmount.y; return@detectDragGestures }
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
                    .padding(bottom = if (showControls && !isLocked) 126.dp else 44.dp, start = 24.dp, end = 24.dp)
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
                Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(bottom = 150.dp)
                    .offset { IntOffset(x, 0) }.width(160.dp),
                cornerRadius = 14.dp, fillAlpha = 0.3f
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(pv.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(90.dp))
                    Text(formatDuration((dragFraction * safeDuration).toLong()), color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(4.dp))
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
            val backIcon = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Icons.Rounded.ArrowForwardIos else Icons.Rounded.ArrowBackIosNew

            // ── شريط علوي نظيف: رجوع • العنوان • مفضلة • صورة داخل صورة • قائمة ⋮ ──
            GlassCard(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 760.dp).fillMaxWidth(),
                cornerRadius = 20.dp, fillAlpha = if (spider.theme == SpiderLayoutTheme.CINEMA_DARK) 0.05f else 0.16f
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.size(42.dp)) {
                        Icon(backIcon, "رجوع", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, softWrap = false,
                        fontFamily = if (spider.theme == SpiderLayoutTheme.CYBER_DECK) FontFamily.Monospace else if (spider.theme.serif) FontFamily.Serif else FontFamily.Default,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp).basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 800, velocity = 40.dp))
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(42.dp)) {
                        Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة", tint = if (isFavorite) spider.primary else Color.White, modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = {
                        val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                        activity?.enterPictureInPictureMode(params)
                    }, modifier = Modifier.size(42.dp)) { Icon(Icons.Rounded.PictureInPictureAlt, "نافذة عائمة", tint = Color.White, modifier = Modifier.size(22.dp)) }
                    IconButton(onClick = { touch(); showTools = true }, modifier = Modifier.size(42.dp)) {
                        Icon(Icons.Rounded.MoreVert, "المزيد", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }

            // ── شريط التحكم السفلي: عمودي (على طريقة Lark) أو نحيف في الأفقي ──
            val tintFor: (BarAct) -> Color = { if (it.active) spider.primary else Color.White }
            val seekKind = when (spider.theme.seek) { SeekKind.LASER, SeekKind.GOLD, SeekKind.SINE, SeekKind.NEUMORPH -> spider.theme.seek; else -> SeekKind.LINE }
            val glassA = if (spider.theme == SpiderLayoutTheme.CINEMA_DARK) 0.06f else 0.20f
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp).widthIn(max = 760.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.End
                ) {
                    // أزرار تخطي المقدمة فوق الزاوية اليمنى
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 85).forEach { sk ->
                            GlassCard(cornerRadius = 16.dp, fillAlpha = 0.3f, onClick = {
                                touch()
                                exoPlayer.seekTo((exoPlayer.currentPosition + sk * 1000L).coerceAtMost(duration.coerceAtLeast(0)))
                                gestureBanner = "⏭ +${sk}ث"
                            }) { Text("+${sk}s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val seekBar: @Composable (Modifier) -> Unit = { mod ->
                        ThemedSeekBar(
                            fraction = if (dragging) dragFraction else (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f),
                            onSeek = { dragging = true; dragFraction = it; touch() },
                            onSeekFinished = { exoPlayer.seekTo((dragFraction * safeDuration).toLong()); dragging = false },
                            modifier = mod, kind = seekKind
                        )
                    }
                    val curText = formatDuration(if (dragging) (dragFraction * safeDuration).toLong() else currentPos)
                    if (!isLandNow) {
                        // عمودي: كبسولة أدوات ← شريط تقديم ← صف التحكم
                        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 22.dp, fillAlpha = glassA) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                                chosenActs.forEach { a -> BarBtn(a.icon, a.label, Modifier.weight(1f), tint = tintFor(a)) { touch(); a.action() } }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                            seekBar(Modifier)
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text(curText, color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp)
                                Text(formatDuration(duration), color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                            Box(Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable { touch(); onOpenQueue() }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.QueueMusic, "قائمة الانتظار", tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable { touch(); onPrevious() }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.SkipPrevious, "السابق", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                            Spacer(Modifier.width(26.dp))
                            ThemedPlayButton(isPlaying = isPlaying, onClick = { touch(); if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }, size = 62.dp)
                            Spacer(Modifier.width(26.dp))
                            Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable { touch(); onNext() }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.SkipNext, "التالي", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    } else {
                        // أفقي: شريط واحد نحيف
                        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 24.dp, fillAlpha = glassA) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(curText, color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp)
                                    seekBar(Modifier.weight(1f).padding(horizontal = 8.dp))
                                    Text(formatDuration(duration), color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp)
                                }
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    chosenActs.take(2).forEach { a -> BarBtn(a.icon, a.label, Modifier.weight(1f), tint = tintFor(a)) { touch(); a.action() } }
                                    BarBtn(Icons.Rounded.QueueMusic, null, Modifier.weight(1f), iconSize = 26.dp) { touch(); onOpenQueue() }
                                    BarBtn(Icons.Rounded.SkipPrevious, null, Modifier.weight(1f), iconSize = 30.dp) { touch(); onPrevious() }
                                    ThemedPlayButton(isPlaying = isPlaying, onClick = { touch(); if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }, size = 44.dp)
                                    BarBtn(Icons.Rounded.SkipNext, null, Modifier.weight(1f), iconSize = 30.dp) { touch(); onNext() }
                                    chosenActs.drop(2).forEach { a -> BarBtn(a.icon, a.label, Modifier.weight(1f), tint = tintFor(a)) { touch(); a.action() } }
                                }
                            }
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
    if (showTools) {
        val resizeLabel = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> "ملاءمة"
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "ملء الشاشة"
            else -> "تمديد"
        }
        val abLabel = when {
            loopPointA != null && loopPointB != null -> "مفعّل"
            loopPointA != null -> "A ← ؟"
            else -> null
        }
        VideoToolsSheet(
            tiles = listOf(
                VTile(Icons.Rounded.NightsStay, "وضع العين الليلي", if (isNightMode) "شغال" else null, isNightMode, false) { isNightMode = !isNightMode },
                VTile(Icons.Rounded.Flip, "قلب الفيديو", if (isMirrored) "معكوس" else null, isMirrored, false) { isMirrored = !isMirrored },
                VTile(Icons.Rounded.Palette, "ألوان الصورة", preset.label, preset != PicturePreset.STANDARD, false) {
                    preset = PicturePreset.entries[(preset.ordinal + 1) % PicturePreset.entries.size]
                    gestureBanner = "🎨 ألوان: ${preset.label}"
                },
                VTile(Icons.Rounded.PhotoCamera, "لقطة شاشة", null, false, true) {
                    scope.launch {
                        val r = saveVideoFrame(context, item.uri, exoPlayer.currentPosition)
                        gestureBanner = if (r.isSuccess) "📸 تم الحفظ في Pictures/SpiderPlay" else "⚠️ تعذر حفظ اللقطة"
                    }
                },
                VTile(Icons.Rounded.Bookmarks, "علامات المشاهد", "${bookmarks.size}", false, true) { showBookmarks = true },
                VTile(Icons.Rounded.Audiotrack, "مسارات الصوت والترجمة", null, false, true) { showTracks = true },
                VTile(Icons.Rounded.Subtitles, "ترجمة خارجية SRT/VTT", if (cues.isNotEmpty()) "✓ محمّلة" else null, cues.isNotEmpty(), true) { subPicker.launch(arrayOf("*/*")) },
                VTile(Icons.Rounded.TextFields, "تنسيق الترجمة", null, false, true) { showSubStyle = true },
                VTile(Icons.Rounded.Info, "فاحص الكودك والملف", null, false, true) { onShowInfo() },
                VTile(Icons.Rounded.AspectRatio, "أبعاد الصورة", resizeLabel, resizeMode != AspectRatioFrameLayout.RESIZE_MODE_FIT, false) {
                    videoScale = 1f; videoOffset = Offset.Zero
                    resizeMode = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                VTile(Icons.Rounded.SkipPrevious, "إطار للخلف", "−1 إطار", false, false) {
                    stepFrame(exoPlayer, -1)
                    gestureBanner = "⏪ إطار للخلف"
                },
                VTile(Icons.Rounded.SkipNext, "إطار للأمام", "+1 إطار", false, false) {
                    stepFrame(exoPlayer, 1)
                    gestureBanner = "⏩ إطار للأمام"
                },
                *allActs.filter { a -> a.id in listOf("rotate", "lock", "speed", "audio", "mv", "pip") && chosenActs.none { it.id == a.id } }
                    .map { a -> VTile(a.icon, a.label, null, a.active, a.id != "speed", a.action) }.toTypedArray(),
                VTile(Icons.Rounded.Share, "مشاركة الفيديو", null, false, true) { onShare() },
                VTile(Icons.Rounded.Repeat, "تكرار مقطع A-B", abLabel, loopPointA != null, false) {
                    when {
                        loopPointA == null -> { loopPointA = currentPos; gestureBanner = "🔁 تم تحديد نقطة البداية A" }
                        loopPointB == null -> { loopPointB = currentPos; gestureBanner = "🔁 تكرار المقطع A-B مفعّل" }
                        else -> { loopPointA = null; loopPointB = null; gestureBanner = "⏹️ تم إلغاء التكرار" }
                    }
                }
            ),
            onDismiss = { showTools = false }
        )
    }
}

/** خطوة إطار واحد (تُوقف التشغيل أولاً وتستخدم بحثاً دقيقاً). */
@androidx.annotation.OptIn(UnstableApi::class)
private fun stepFrame(p: ExoPlayer, dir: Int) {
    val fps = p.videoFormat?.frameRate?.takeIf { it > 1f } ?: 25f
    val ms = (1000f / fps).toLong().coerceAtLeast(1L)
    p.pause()
    p.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
    p.seekTo((p.currentPosition + dir * ms).coerceAtLeast(0L))
}

private class BarAct(val id: String, val icon: ImageVector, val label: String, val active: Boolean, val action: () -> Unit)

/** زر صغير في شريط التحكم السفلي: أيقونة + اسم مصغّر اختياري. */
@Composable
private fun BarBtn(
    icon: ImageVector,
    label: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    iconSize: Dp = 22.dp,
    onClick: () -> Unit
) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).clickable { onClick() }.padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label ?: "", tint = tint, modifier = Modifier.size(iconSize))
        if (label != null) Text(label, color = tint.copy(alpha = 0.85f), fontSize = 9.sp, maxLines = 1, softWrap = false)
    }
}

private class VTile(
    val icon: ImageVector,
    val label: String,
    val sub: String?,
    val active: Boolean,
    val closes: Boolean,
    val onClick: () -> Unit
)

/** قائمة زجاجية شفافة (⋮) تضم كل أدوات الفيديو الثانوية. */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoToolsSheet(tiles: List<VTile>, onDismiss: () -> Unit) {
    val primary = LocalSpider.current.primary
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E111A).copy(alpha = 0.90f),
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.35f)
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("أدوات الفيديو", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
            tiles.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { t ->
                        GlassCard(
                            Modifier.weight(1f).height(90.dp), cornerRadius = 18.dp, fillAlpha = 0.12f,
                            highlight = t.active, onClick = { t.onClick(); if (t.closes) onDismiss() }
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(6.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(t.icon, t.label, tint = if (t.active) primary else Color.White, modifier = Modifier.size(26.dp))
                                Spacer(Modifier.height(4.dp))
                                Text(t.label, color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 13.sp)
                                if (t.sub != null) Text(t.sub, color = primary, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
