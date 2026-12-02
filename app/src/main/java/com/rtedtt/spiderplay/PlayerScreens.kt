package com.rtedtt.spiderplay

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.util.Rational
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

@OptIn(UnstableApi::class)
@Composable
fun FullScreenVideoPlayer(
    exoPlayer: ExoPlayer,
    item: MediaItemModel,
    isPlaying: Boolean,
    currentPos: Long,
    duration: Long,
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var showControls by remember { mutableStateOf(true) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var gestureBanner by remember { mutableStateOf<String?>(null) }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    LaunchedEffect(gestureBanner) {
        if (gestureBanner != null) {
            delay(900)
            gestureBanner = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { offset ->
                        if (offset.x < size.width / 2f) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000).coerceAtLeast(0))
                            gestureBanner = "⏪ -10 ثواني"
                        } else {
                            exoPlayer.seekTo((exoPlayer.currentPosition + 10_000).coerceAtMost(duration.coerceAtLeast(0)))
                            gestureBanner = "⏩ +10 ثواني"
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val x = change.position.x
                    val deltaY = -dragAmount.y / size.height
                    if (x < size.width / 2f) {
                        // تحكم في السطوع
                        activity?.window?.let { win ->
                            val lp = win.attributes
                            val currentBright = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                            val newBright = (currentBright + deltaY * 1.4f).coerceIn(0.05f, 1.0f)
                            lp.screenBrightness = newBright
                            win.attributes = lp
                            gestureBanner = "☀️ السطوع ${(newBright * 100).toInt()}%"
                        }
                    } else {
                        // تحكم في الصوت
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
            modifier = Modifier.fillMaxSize()
        )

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
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }

        if (showControls) {
            // الشريط العلوي الزجاجي
            GlassCard(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .fillMaxWidth(),
                cornerRadius = 22.dp,
                fillAlpha = 0.16f
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        onClose()
                    }) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "رجوع", tint = Color.White)
                    }
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    // زر النافذة العائمة PiP
                    IconButton(onClick = {
                        val params = PictureInPictureParams.Builder()
                            .setAspectRatio(Rational(16, 9))
                            .build()
                        activity?.enterPictureInPictureMode(params)
                    }) {
                        Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "نافذة عائمة", tint = Color.White)
                    }
                    // زر تدوير الشاشة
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

            // لوحة التحكم السفلية الزجاجية
            GlassCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(12.dp)
                    .fillMaxWidth(),
                cornerRadius = 24.dp,
                fillAlpha = 0.18f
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
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                        Text(formatDuration(duration), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // سرعة التشغيل
                        TextButton(onClick = {
                            val nextSpeed = when (speed) {
                                1.0f -> 1.25f
                                1.25f -> 1.5f
                                1.5f -> 2.0f
                                else -> 1.0f
                            }
                            onSpeedChange(nextSpeed)
                        }) {
                            Text("${speed}x", color = SpiderCyan, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onPrevious) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "السابق", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        IconButton(onClick = {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000).coerceAtLeast(0))
                        }) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "-10", tint = Color.White, modifier = Modifier.size(28.dp))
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
                        IconButton(onClick = {
                            exoPlayer.seekTo((exoPlayer.currentPosition + 10_000).coerceAtMost(safeDuration))
                        }) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "+10", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        IconButton(onClick = onNext) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "التالي", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        // مقاس الشاشة
                        IconButton(onClick = {
                            resizeMode = when (resizeMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        }) {
                            Icon(Icons.Rounded.AspectRatio, contentDescription = "الأبعاد", tint = Color.White)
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
        fillAlpha = 0.16f,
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
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.subtitle,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = SpiderCrimson,
                trackColor = Color.White.copy(alpha = 0.15f)
            )
        }
    }
}

@Composable
fun FullScreenAudioPlayer(
    exoPlayer: ExoPlayer,
    item: MediaItemModel,
    isPlaying: Boolean,
    currentPos: Long,
    duration: Long,
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit
) {
    GlassAmbientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "تصغير", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Text("قيد التشغيل الآن", color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.SemiBold)
                TextButton(onClick = {
                    val nextSpeed = if (speed == 1.0f) 1.25f else if (speed == 1.25f) 1.5f else 1.0f
                    onSpeedChange(nextSpeed)
                }) {
                    Text("${speed}x", color = SpiderCyan, fontWeight = FontWeight.Bold)
                }
            }

            GlassCard(
                modifier = Modifier.size(270.dp),
                cornerRadius = 32.dp,
                fillAlpha = 0.14f
            ) {
                MediaThumbnailBox(item = item, modifier = Modifier.fillMaxSize(), cornerRadius = 32)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.subtitle,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 28.dp,
                fillAlpha = 0.14f
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    val safeDuration = duration.coerceAtLeast(1L)
                    Slider(
                        value = (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f),
                        onValueChange = { exoPlayer.seekTo((it * safeDuration).toLong()) },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = SpiderCrimson,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                        Text(formatDuration(duration), color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
            modifier = Modifier.size(28.dp)
        )
        val modelUri = if (item.isVideo) item.uri else item.albumArtUri
        if (modelUri != null) {
            val request = remember(modelUri, item.isVideo) {
                ImageRequest.Builder(context)
                    .data(modelUri)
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
