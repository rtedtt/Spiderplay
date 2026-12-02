package com.rtedtt.spiderplay

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.util.Rational
import androidx.annotation.OptIn
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2

@OptIn(UnstableApi::class)
@Composable
fun FullScreenVideoPlayer(
    exoPlayer: ExoPlayer,
    item: MediaItemModel,
    isPlaying: Boolean,
    currentPos: Long,
    duration: Long,
    speed: Float,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSwitchToAudioOrMv: (Boolean) -> Unit, // false = audio bg, true = MV mode
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isNightMode by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var gestureBanner by remember { mutableStateOf<String?>(null) }

    // A-B Loop states
    var loopPointA by remember { mutableStateOf<Long?>(null) }
    var loopPointB by remember { mutableStateOf<Long?>(null) }

    // Pinch-to-Zoom & Pan states
    var videoScale by remember { mutableFloatStateOf(1f) }
    var videoOffset by remember { mutableStateOf(Offset.Zero) }

    // Hold-to-2x speed state
    var isHold2x by remember { mutableStateOf(false) }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    // مراقبة تكرار المقطع A-B
    LaunchedEffect(currentPos, loopPointA, loopPointB) {
        val a = loopPointA
        val b = loopPointB
        if (a != null && b != null && b > a && currentPos >= b) {
            exoPlayer.seekTo(a)
        }
    }

    LaunchedEffect(gestureBanner) {
        if (gestureBanner != null && !isHold2x) {
            delay(950)
            gestureBanner = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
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
                        val newScale = (videoScale * zoom).coerceIn(1f, 4f)
                        videoScale = newScale
                        if (newScale > 1.02f) {
                            videoOffset += pan
                            gestureBanner = "🔍 تكبير ${(newScale * 100).toInt()}%"
                        } else {
                            videoOffset = Offset.Zero
                        }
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
                                val currentBright = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                val newBright = (currentBright + deltaY * 1.4f).coerceIn(0.05f, 1.0f)
                                lp.screenBrightness = newBright
                                win.attributes = lp
                                gestureBanner = "☀️ السطوع ${(newBright * 100).toInt()}%"
                            }
                        } else {
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val step = if (deltaY > 0.02f) 1 else if (deltaY < -0.02f) -1 else 0
                            if (step != 0) {
                                val newVol = (curVol + step).coerceIn(0, maxVolume)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                                gestureBanner = "🔊 الصوت ${(newVol * 100 / maxVolume)}%"
                            }
                        }
                    }
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = resizeMode
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = videoScale,
                    scaleY = videoScale,
                    translationX = videoOffset.x,
                    translationY = videoOffset.y
                )
        )

        // طبقة الوضع الليلي لحماية العين
        if (isNightMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFF8C00).copy(alpha = 0.22f))
            )
        }

        if (gestureBanner != null) {
            GlassCard(
                modifier = Modifier.align(Alignment.Center),
                cornerRadius = 18.dp,
                fillAlpha = 0.25f
            ) {
                Text(
                    text = gestureBanner ?: "",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }

        if (isLocked) {
            if (showControls) {
                GlassCard(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(16.dp),
                    cornerRadius = 20.dp,
                    onClick = { isLocked = false }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = "فك القفل", tint = SpiderCrimson)
                        Spacer(Modifier.width(6.dp))
                        Text("اضغط لفك القفل", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (showControls) {
            // الشريط العلوي
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    fillAlpha = 0.16f
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            onClose()
                        }) {
                            Icon(Icons.Rounded.ArrowBackIosNew, contentDescription = "رجوع", tint = Color.White)
                        }
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1f)
                                .basicMarquee()
                        )
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "مفضلة",
                                tint = if (isFavorite) SpiderCrimson else Color.White
                            )
                        }
                        IconButton(onClick = {
                            val params = PictureInPictureParams.Builder()
                                .setAspectRatio(Rational(16, 9))
                                .build()
                            activity?.enterPictureInPictureMode(params)
                        }) {
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "نافذة عائمة", tint = Color.White)
                        }
                        IconButton(onClick = {
                            val isLand = activity?.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            activity?.requestedOrientation = if (isLand) {
                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            }
                        }) {
                            Icon(Icons.Rounded.ScreenRotation, contentDescription = "تدوير", tint = Color.White)
                        }
                    }
                }

                // شريط أدوات الفيديو السريعة (خلفية صوتية، وضع MV، قفل، تكرار A-B، الوضع الليلي)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassCategoryPill(
                        label = "🎧 صوت بالخلفية",
                        selected = false,
                        onClick = { onSwitchToAudioOrMv(false) }
                    )
                    GlassCategoryPill(
                        label = "🎬 وضع MV",
                        selected = false,
                        onClick = { onSwitchToAudioOrMv(true) }
                    )
                    GlassCategoryPill(
                        label = if (isNightMode) "🌙 ليلي: شغال" else "🌙 ليلي",
                        selected = isNightMode,
                        onClick = { isNightMode = !isNightMode }
                    )
                }
            }

            // لوحة التحكم السفلية (LTR ثابت)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                GlassCard(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(12.dp)
                        .fillMaxWidth(),
                    cornerRadius = 24.dp,
                    fillAlpha = 0.20f
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val safeDuration = duration.coerceAtLeast(1L)
                        Slider(
                            value = (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f),
                            onValueChange = { fraction ->
                                exoPlayer.seekTo((fraction * safeDuration).toLong())
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = SpiderCrimson,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)

                            // زر تكرار A-B
                            TextButton(
                                onClick = {
                                    when {
                                        loopPointA == null -> {
                                            loopPointA = currentPos
                                            gestureBanner = "🔁 تم تحديد نقطة البداية A"
                                        }
                                        loopPointB == null -> {
                                            loopPointB = currentPos
                                            gestureBanner = "🔁 تكرار المقطع A-B مفعّل"
                                        }
                                        else -> {
                                            loopPointA = null
                                            loopPointB = null
                                            gestureBanner = "⏹️ تم إلغاء التكرار"
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                val abText = when {
                                    loopPointA != null && loopPointB != null -> "A-B 🔁"
                                    loopPointA != null -> "A -> ?"
                                    else -> "A-B"
                                }
                                Text(abText, color = if (loopPointA != null) SpiderCyan else Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            Text(formatDuration(duration), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                        }

                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { isLocked = true }) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = "قفل", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            TextButton(onClick = {
                                val nextSpeed = when (speed) {
                                    1.0f -> 1.25f
                                    1.25f -> 1.5f
                                    1.5f -> 2.0f
                                    else -> 1.0f
                                }
                                onSpeedChange(nextSpeed)
                            }) {
                                Text("${speed}x", color = SpiderCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            IconButton(onClick = onPrevious) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = "السابق", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "تشغيل/إيقاف",
                                    tint = Color(0xFF111318),
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            IconButton(onClick = onNext) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = "التالي", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                            IconButton(onClick = {
                                videoScale = 1f
                                videoOffset = Offset.Zero
                                resizeMode = when (resizeMode) {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            }) {
                                Icon(Icons.Rounded.AspectRatio, contentDescription = "الأبعاد", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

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
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp),
        cornerRadius = 22.dp,
        fillAlpha = 0.25f,
        solidBackdrop = true,
        onClick = onOpenFull
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaThumbnailBox(item = item, modifier = Modifier.size(44.dp), cornerRadius = 12)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        text = if (item.isVideo) "🎬 وضع MV • ${item.subtitle}" else item.subtitle,
                        color = Color.White.copy(alpha = 0.70f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onTogglePlay) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "تشغيل",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        IconButton(onClick = onNext) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "التالي",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = SpiderCrimson,
                    trackColor = Color.White.copy(alpha = 0.15f)
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun FullScreenAudioPlayer(
    exoPlayer: ExoPlayer,
    item: MediaItemModel,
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
    onClose: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val palette = remember(item.uniqueKey) { paletteForItem(item) }

    // أنيميشن دوران الأسطوانة والهالة الضوئية
    val infiniteTransition = rememberInfiniteTransition(label = "vinylSpin")
    val autoSpinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spinAngle"
    )
    val haloScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloPulse"
    )

    var manualScratchAngle by remember { mutableFloatStateOf(0f) }
    var isScratching by remember { mutableStateOf(false) }

    GlassAmbientBackground(
        accentPrimary = palette.primaryGlow,
        accentSecondary = palette.secondaryGlow
    ) {
        if (isLandscape) {
            // وضع الأسطوانة الدوارة التفاعلية عند قلب الشاشة بالعرض (Landscape Vinyl Turntable)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // النصف الأيسر: أسطوانة الفينيل التفاعلية
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    val activeRotation = (if (isPlaying && !isScratching) autoSpinAngle else 0f) + manualScratchAngle
                    var lastTouchAngle by remember { mutableFloatStateOf(0f) }

                    Box(
                        modifier = Modifier
                            .size(250.dp)
                            .pointerInput(duration) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        isScratching = true
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        lastTouchAngle = atan2(offset.y - cy, offset.x - cx)
                                    },
                                    onDragEnd = { isScratching = false },
                                    onDragCancel = { isScratching = false },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        val currentAngle = atan2(change.position.y - cy, change.position.x - cx)
                                        var delta = currentAngle - lastTouchAngle
                                        if (delta > PI) delta -= (2 * PI).toFloat()
                                        if (delta < -PI) delta += (2 * PI).toFloat()
                                        lastTouchAngle = currentAngle
                                        manualScratchAngle += Math.toDegrees(delta.toDouble()).toFloat()

                                        val seekDeltaMs = ((delta / (2f * PI.toFloat())) * 30_000f).toLong()
                                        val target = (exoPlayer.currentPosition + seekDeltaMs)
                                            .coerceIn(0L, duration.coerceAtLeast(1L))
                                        exoPlayer.seekTo(target)
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // رسم أسطوانة الفينيل
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .rotate(activeRotation)
                        ) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF1A1D24), Color(0xFF090A0E), Color(0xFF1E222B))
                                )
                            )
                            // أخاديد الأسطوانة
                            listOf(0.88f, 0.78f, 0.68f, 0.58f).forEach { ratio ->
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.08f),
                                    radius = (size.minDimension / 2f) * ratio,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
                                )
                            }
                        }
                        // صورة الأغنية في منتصف الأسطوانة
                        MediaThumbnailBox(
                            item = item,
                            modifier = Modifier
                                .size(110.dp)
                                .rotate(activeRotation)
                                .clip(CircleShape)
                                .border(2.dp, palette.primaryGlow, CircleShape),
                            cornerRadius = 55
                        )
                        // ثقب الأسطوانة المركزي
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0B0D13))
                                .border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                        )
                    }

                    Text(
                        text = "💿 لفّ الأسطوانة بإصبعك للتقديم والترجيع",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }

                // النصف الأيمن: بيانات الأغنية وأزرار التحكم
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "تصغير", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        Row {
                            IconButton(onClick = onToggleFavorite) {
                                Icon(
                                    if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "مفضلة",
                                    tint = if (isFavorite) SpiderCrimson else Color.White
                                )
                            }
                            IconButton(onClick = onOpenEqualizer) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = "معادل", tint = SpiderCyan)
                            }
                        }
                    }

                    Column {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Text(
                            text = item.subtitle,
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        GlassCard(cornerRadius = 22.dp, fillAlpha = 0.14f) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                val safeDuration = duration.coerceAtLeast(1L)
                                Slider(
                                    value = (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f),
                                    onValueChange = { exoPlayer.seekTo((it * safeDuration).toLong()) },
                                    colors = SliderDefaults.colors(
                                        thumbColor = Color.White,
                                        activeTrackColor = palette.primaryGlow
                                    )
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                    Text(formatDuration(duration), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = onPrevious) {
                                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "السابق", tint = Color.White, modifier = Modifier.size(32.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                            .clickable {
                                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = "تشغيل",
                                            tint = Color(0xFF111318),
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                    IconButton(onClick = onNext) {
                                        Icon(Icons.Rounded.SkipNext, contentDescription = "التالي", tint = Color.White, modifier = Modifier.size(32.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // الوضع الطولي الفخم (Portrait Glass Audio + MV Player)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // الشريط العلوي
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "تصغير", tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (item.isVideo) "مشغل MV الهجين" else "قيد التشغيل الآن",
                            color = Color.White.copy(alpha = 0.9f),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        if (sleepRemainingMin != null) {
                            Text("💤 إيقاف بعد $sleepRemainingMin د", color = SpiderCyan, fontSize = 11.sp)
                        }
                    }
                    TextButton(onClick = {
                        val nextSpeed = if (speed == 1.0f) 1.25f else if (speed == 1.25f) 1.5f else 1.0f
                        onSpeedChange(nextSpeed)
                    }) {
                        Text("${speed}x", color = SpiderCyan, fontWeight = FontWeight.Bold)
                    }
                }

                // أزرار التبديل السريع بين MV والصوت فقط وملء الشاشة لو الملف فيديو
                if (item.isVideo) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassCategoryPill(
                            label = "🎬 فيديو MV",
                            selected = isMvVideoVisible,
                            onClick = { if (!isMvVideoVisible) onToggleMvVideo() }
                        )
                        GlassCategoryPill(
                            label = "🎧 صوت فقط",
                            selected = !isMvVideoVisible,
                            onClick = { if (isMvVideoVisible) onToggleMvVideo() }
                        )
                        GlassCategoryPill(
                            label = "⛶ تكبير",
                            selected = false,
                            onClick = onExpandFullVideo
                        )
                    }
                }

                // إطار الغلاف أو شاشة الـ MV المصغرة مع الهالة الضوئية
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(if (item.isVideo && isMvVideoVisible) 295.dp else 270.dp)
                            .scale(if (isPlaying) haloScale else 1f)
                            .clip(RoundedCornerShape(34.dp))
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        palette.primaryGlow.copy(alpha = 0.35f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    GlassCard(
                        modifier = if (item.isVideo && isMvVideoVisible) {
                            Modifier
                                .fillMaxWidth()
                                .height(215.dp)
                        } else {
                            Modifier.size(255.dp)
                        },
                        cornerRadius = 28.dp,
                        fillAlpha = 0.16f
                    ) {
                        if (item.isVideo && isMvVideoVisible) {
                            AndroidView(
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        player = exoPlayer
                                        useController = false
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    }
                                },
                                update = { it.player = exoPlayer },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            MediaThumbnailBox(item = item, modifier = Modifier.fillMaxSize(), cornerRadius = 28)
                        }
                    }
                }

                // اسم الأغنية والفنان + أزرار الأدوات الصوتية
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .basicMarquee()
                    )
                    Text(
                        text = item.subtitle,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    // صف أدوات الصوت الاحترافية (المفضلة، المعادل، مؤقت النوم، تدوير للأسطوانة)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "مفضلة",
                                tint = if (isFavorite) SpiderCrimson else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        IconButton(onClick = onOpenEqualizer) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "معادل الصوت",
                                tint = SpiderCyan,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        IconButton(onClick = onOpenSleepTimer) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = "مؤقت النوم",
                                tint = if (sleepRemainingMin != null) SpiderCrimson else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }

                // لوحة أزرار التشغيل وشريط التقديم (LTR ثابت)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 28.dp,
                        fillAlpha = 0.16f
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            val safeDuration = duration.coerceAtLeast(1L)
                            Slider(
                                value = (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f),
                                onValueChange = { exoPlayer.seekTo((it * safeDuration).toLong()) },
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = palette.primaryGlow,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                                Text(formatDuration(duration), color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = {
                                    exoPlayer.seekTo((exoPlayer.currentPosition - 10_000).coerceAtLeast(0))
                                }) {
                                    Icon(Icons.Rounded.Replay10, contentDescription = "-10", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(26.dp))
                                }
                                IconButton(onClick = onPrevious) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "السابق", tint = Color.White, modifier = Modifier.size(36.dp))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(66.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                        .clickable {
                                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "تشغيل",
                                        tint = Color(0xFF111318),
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                                IconButton(onClick = onNext) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "التالي", tint = Color.White, modifier = Modifier.size(36.dp))
                                }
                                IconButton(onClick = {
                                    exoPlayer.seekTo((exoPlayer.currentPosition + 10_000).coerceAtMost(safeDuration))
                                }) {
                                    Icon(Icons.Rounded.Forward10, contentDescription = "+10", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(26.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MediaThumbnailBox(
    item: MediaItemModel,
    modifier: Modifier = Modifier,
    cornerRadius: Int = 16
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        SpiderCrimson.copy(alpha = 0.35f),
                        Color(0xFF232836)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (item.isVideo) Icons.Rounded.Movie else Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.65f),
            modifier = Modifier.size(26.dp)
        )
        val modelUri = if (item.isVideo) item.uri else item.albumArtUri
        if (modelUri != null) {
            val request = remember(modelUri, item.isVideo) {
                ImageRequest.Builder(context)
                    .data(modelUri)
                    .size(240, 240)
                    .apply {
                        if (item.isVideo) decoderFactory(VideoFrameDecoder.Factory())
                    }
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
