@file:kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.rtedtt.spiderplay

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.os.Build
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import coil.imageLoader
import kotlin.math.sin
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.draw.blur


// ───────────────────────── أدوات صغيرة مشتركة ─────────────────────────

@Composable
private fun SmallIconBtn(icon: ImageVector, desc: String, tint: Color, size: Dp = 40.dp, iconSize: Dp = 24.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** صف التحكم بدون أي صندوق: عشوائي • -10 • السابق • تشغيل • التالي • +10 • تكرار. */
@Composable
private fun AudioControls(
    exoPlayer: ExoPlayer,
    shuffle: Boolean,
    repeat: Int,
    isPlaying: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    playSize: Dp,
    compact: Boolean,
    onQueue: () -> Unit = {}
) {
    val accent = LocalSpider.current.primary
    val idle = Color.White.copy(alpha = 0.72f)
    val softScope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        SmallIconBtn(Icons.Rounded.Shuffle, "عشوائي", if (shuffle) accent else idle, iconSize = 22.dp) {
            exoPlayer.shuffleModeEnabled = !exoPlayer.shuffleModeEnabled
        }
        val skipMs = if (exoPlayer.duration > 15 * 60_000L) 15_000L else 10_000L
        if (!compact) {
            if (exoPlayer.duration > 15 * 60_000L) SmallIconBtn(Icons.Rounded.Replay10, "-${skipMs / 1000}", idle, iconSize = 26.dp) {
                exoPlayer.seekTo((exoPlayer.currentPosition - skipMs).coerceAtLeast(0))
            } else SmallIconBtn(Icons.Rounded.QueueMusic, "قائمة الانتظار", Color.White, iconSize = 24.dp, onClick = onQueue)
        }
        SmallIconBtn(Icons.Rounded.SkipPrevious, "السابق", Color.White, size = 46.dp, iconSize = 34.dp, onClick = onPrevious)
        ThemedPlayButton(isPlaying = isPlaying, onClick = { softToggle(exoPlayer, softScope) }, size = playSize)
        SmallIconBtn(Icons.Rounded.SkipNext, "التالي", Color.White, size = 46.dp, iconSize = 34.dp, onClick = onNext)
        if (!compact) SmallIconBtn(Icons.Rounded.Forward10, "+${skipMs / 1000}", idle, iconSize = 26.dp) {
            exoPlayer.seekTo((exoPlayer.currentPosition + skipMs).coerceAtMost(exoPlayer.duration.coerceAtLeast(0L)))
        }
        SmallIconBtn(
            if (repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "تكرار",
            if (repeat == Player.REPEAT_MODE_OFF) idle else accent, iconSize = 22.dp
        ) {
            exoPlayer.repeatMode = when (exoPlayer.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
}

private class ToolItem(val icon: ImageVector?, val label: String, val text: String?, val active: Boolean, val tint: Color?, val onClick: () -> Unit)

/** شريط الأدوات: أيقونات صغيرة، أو "لوحة أيقونات" بأسماء (ثيم Noir). */
@Composable
private fun AudioToolsRow(labeled: Boolean, tools: List<ToolItem>) {
    val accent = LocalSpider.current.primary
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        tools.forEach { t ->
            val col = t.tint ?: if (t.active) accent else Color.White.copy(alpha = 0.82f)
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { t.onClick() }.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (t.icon != null) Icon(t.icon, t.label, tint = col, modifier = Modifier.size(if (labeled) 22.dp else 24.dp))
                else Text(t.text ?: "", color = col, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.height(if (labeled) 22.dp else 24.dp).wrapContentHeight())
                if (labeled) Text(t.label, color = col.copy(alpha = 0.85f), fontSize = 10.sp, maxLines = 1)
            }
        }
    }
}

// ───────────────────────── المشغل المصغر (نحيف وحديث) ─────────────────────────

@Composable
fun AudioMiniPlayer(
    item: MediaItemModel,
    isPlaying: Boolean,
    progress: Float,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenFull: () -> Unit,
    modifier: Modifier = Modifier,
    onPrevious: () -> Unit = {}
) {
    val spider = LocalSpider.current
    val t = spider.theme
    val tick = rememberHaptic()
    val noir = t == SpiderLayoutTheme.NOIR_VINYL
    val roundArt = noir || t == SpiderLayoutTheme.NEUMORPH_MINIMAL || t == SpiderLayoutTheme.OCEAN_ABYSS
    val h = t.miniHeight.dp
    GlassCard(
        modifier.fillMaxWidth().height(h).pointerInput(Unit) {
            var dx = 0f
            detectHorizontalDragGestures(
                onDragStart = { dx = 0f },
                onDragEnd = { if (dx < -110f) { tick(); onNext() } else if (dx > 110f) { tick(); onPrevious() } }
            ) { change, d -> change.consume(); dx += d }
        },
        cornerRadius = if (t.shape == ShapeKind.ROUND) 22.dp else 14.dp, fillAlpha = 0.25f, solidBackdrop = true, onClick = onOpenFull) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                MediaThumbnailBox(item, Modifier.size(h - 20.dp), if (roundArt) 300 else 10)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1,
                        modifier = Modifier.basicMarquee(),
                        fontFamily = if (t == SpiderLayoutTheme.CYBER_DECK) FontFamily.Monospace else if (t.serif) FontFamily.Serif else FontFamily.Default
                    )
                    Text(
                        if (item.isVideo) "🎬 MV • ${item.subtitle}" else item.subtitle,
                        color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (noir) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).border(1.5.dp, spider.primary, CircleShape).clickable { onTogglePlay() },
                                contentAlignment = Alignment.Center
                            ) { Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "تشغيل", tint = spider.primary, modifier = Modifier.size(20.dp)) }
                        } else {
                            IconButton(onClick = onTogglePlay, modifier = Modifier.size(38.dp)) {
                                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "تشغيل", tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                        }
                        IconButton(onClick = onNext, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Rounded.SkipNext, "التالي", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                ThemedMiniProgress(progress)
            }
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
    onDownload: (() -> Unit)? = null,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spider = LocalSpider.current
    val theme = spider.theme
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

    val halo = rememberPhase(isPlaying, 1600)
    val safeDuration = duration.coerceAtLeast(1L)
    val frac = (currentPos.toFloat() / safeDuration).coerceIn(0f, 1f)
    val seedVal = remember(item.uniqueKey) { abs(item.title.hashCode() % 97) }
    val rimColor = if (theme == SpiderLayoutTheme.CLASSIC_VINYL) Color(0xFFD4B06A) else accent
    val labelTint: Color? = if (theme == SpiderLayoutTheme.NOIR_VINYL) Color(0xFFE63946) else null
    val swipeTick = rememberHaptic()
    val seekBy: (Long) -> Unit = { d -> exoPlayer.seekTo((exoPlayer.currentPosition + d).coerceIn(0L, safeDuration)) }

    @Composable
    fun MoreMenu() {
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

    ThemedBackground(palette.primaryGlow, palette.secondaryGlow) {
        if (item.isVideo && isMvVideoVisible) {
            MvFullView(exoPlayer, item, frac, currentPos, duration, safeDuration, isPlaying, isFavorite, onToggleFavorite, onToggleMvVideo, onPrevious, onNext, onOpenQueue, onClose)
        } else if (isLandscape) {
            // ── الوضع الأفقي: أدوات مدمجة يسار + أسطوانة وذراع يمين بلا فراغات ──
            val tightLand = LocalConfiguration.current.screenWidthDp < 680
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            SmallIconBtn(Icons.Rounded.KeyboardArrowDown, "تصغير", Color.White, iconSize = 30.dp, onClick = onClose)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SmallIconBtn(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة", if (isFavorite) accent else Color.White, onClick = onToggleFavorite)
                                if (!tightLand) SmallIconBtn(Icons.Rounded.QueueMusic, "القائمة", Color.White, onClick = onOpenQueue)
                                SmallIconBtn(Icons.Rounded.GraphicEq, "معادل", SpiderCyan, onClick = onOpenEqualizer)
                                MoreMenu()
                            }
                        }
                        Column {
                            Text(
                                item.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                modifier = Modifier.basicMarquee(), fontFamily = if (theme.serif) FontFamily.Serif else FontFamily.Default
                            )
                            Text(item.subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
                        }
                        Column {
                            ThemedSeekBar(frac, { exoPlayer.seekTo((it * safeDuration).toLong()) }, seed = seedVal)
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                Text(formatDuration(duration), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                            }
                        }
                        AudioControls(exoPlayer, shuffle, repeat, isPlaying, onPrevious, onNext, playSize = if (tightLand) 48.dp else 54.dp, compact = true)
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        VinylTurntableWithTonearm(
                            item = item, isPlaying = isPlaying, progress = frac, onSeekBy = seekBy,
                            modifier = Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true),
                            rim = rimColor, labelTint = labelTint
                        )
                    }
                }
            }
        } else {
            // ── الوضع الرأسي: تخطيط متناسب (بلا تمرير) — منطقة الغلاف تأخذ المساحة المتبقية ──
            var lrcOffsetMs by remember(item.uniqueKey) { mutableLongStateOf(0L) }
            val titleFont = when {
                theme == SpiderLayoutTheme.CYBER_DECK -> FontFamily.Monospace
                theme.serif -> FontFamily.Serif
                else -> FontFamily.Default
            }
            val startAlign = theme.player == PlayerKind.HUD || theme.player == PlayerKind.SQUARE ||
                theme.player == PlayerKind.LAYERED || theme.player == PlayerKind.WIDE || theme == SpiderLayoutTheme.NOIR_VINYL
            val coverColor = if (!spider.amoled && theme != SpiderLayoutTheme.CINEMA_DARK) rememberCoverColor(item) else null
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val screenH = maxHeight
                val compact = screenH < 660.dp
                // تدرج لوني ديناميكي من ألوان الغلاف نفسه
                if (coverColor != null && !spider.saver) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(coverColor.copy(alpha = 0.60f), coverColor.copy(alpha = 0.22f), Color.Transparent))))
                }
                // تدرج ديناميكي من الغلاف (ضبابي) خلف الواجهة
                if (!spider.saver && !spider.amoled && Build.VERSION.SDK_INT >= 31 &&
                    (theme.player == PlayerKind.BLUR || theme.player == PlayerKind.COVER || theme.player == PlayerKind.STACK || theme.player == PlayerKind.CIRCLE)
                ) {
                    MediaThumbnailBox(item, Modifier.fillMaxSize().blur(80.dp).graphicsLayer { alpha = 0.38f }, 0, 128)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
                }
                Column(
                    Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // الشريط العلوي
                    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "تصغير", tint = Color.White, modifier = Modifier.size(32.dp)) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (item.isVideo) "مشغل MV الهجين" else "قيد التشغيل الآن", color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.Bold, fontSize = 14.sp, fontFamily = titleFont)
                            if (sleepRemainingMin != null) Text("💤 إيقاف بعد $sleepRemainingMin د", color = SpiderCyan, fontSize = 11.sp)
                        }
                        MoreMenu()
                    }
                    if (item.isVideo) {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GlassCategoryPill("🎬 فيديو MV", isMvVideoVisible) { if (!isMvVideoVisible) onToggleMvVideo() }
                            GlassCategoryPill("🎧 صوت فقط", !isMvVideoVisible) { if (isMvVideoVisible) onToggleMvVideo() }
                            GlassCategoryPill("⛶ فيديو كامل", false, onExpandFullVideo)
                        }
                    }

                    // منطقة الغلاف: تملأ المتبقي وتختار المقاس الأنسب
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxWidth().pointerInput(theme.player) {
                            var dy = 0f
                            detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = { if (dy > 150f) onClose() }) { _, d -> dy += d }
                        }.pointerInput(theme.player) {
                            if (theme.player != PlayerKind.VINYL) {
                                var dx = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { dx = 0f },
                                    onDragEnd = { if (dx < -120f) { swipeTick(); onNext() } else if (dx > 120f) { swipeTick(); onPrevious() } }
                                ) { change, d -> change.consume(); dx += d }
                            }
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        val cap = if (theme == SpiderLayoutTheme.NOIR_VINYL) 460.dp else 400.dp
                        val side = minOf(maxWidth, maxHeight).coerceAtMost(cap)
                        val showMv = item.isVideo && isMvVideoVisible
                        if (showLyrics || showMv) {
                            GlassCard(Modifier.fillMaxSize().padding(vertical = 6.dp), cornerRadius = 28.dp, fillAlpha = 0.16f) {
                                Column(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(1f).fillMaxWidth()) {
                                        when {
                                            showLyrics && lyrics.isNotEmpty() -> LyricsView(lyrics, currentPos + lrcOffsetMs, { exoPlayer.seekTo((it - lrcOffsetMs).coerceAtLeast(0L)) }, Modifier.fillMaxSize())
                                            showLyrics -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(20.dp)) {
                                                    Text("لا توجد كلمات متزامنة لهذا المقطع", color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                                    Spacer(Modifier.height(6.dp))
                                                    Text("ضع ملف .lrc بنفس اسم الأغنية أو اختره يدوياً", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, textAlign = TextAlign.Center)
                                                    Spacer(Modifier.height(10.dp))
                                                    Button(onClick = { lrcPicker.launch(arrayOf("*/*")) }, colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("اختيار ملف .lrc", color = Color.White) }
                                                }
                                            }
                                            else -> AndroidView(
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
                                        }
                                    }
                                    if (showLyrics && lyrics.isNotEmpty()) {
                                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                            GlassCategoryPill("⏪ −0.5ث", false) { lrcOffsetMs -= 500L }
                                            Text(String.format(java.util.Locale.US, " %+.1fs ", lrcOffsetMs / 1000f), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                            GlassCategoryPill("+0.5ث ⏩", false) { lrcOffsetMs += 500L }
                                        }
                                    }
                                }
                            }
                        } else {
                            when (theme.player) {
                                PlayerKind.VINYL -> VinylTurntableWithTonearm(
                                    item = item, isPlaying = isPlaying, progress = frac, onSeekBy = seekBy,
                                    modifier = Modifier.size(side), rim = rimColor, labelTint = labelTint
                                )
                                PlayerKind.STACK -> StackedArt(item, rotated = true, side = (side - 52.dp).coerceAtLeast(150.dp))
                                PlayerKind.LAYERED -> StackedArt(item, rotated = false, side = (side - 52.dp).coerceAtLeast(150.dp))
                                PlayerKind.FRAMED -> GoldFramedArt(item, side = side * 0.92f)
                                PlayerKind.RING -> RingArt(item, frac, side * 0.92f)
                                PlayerKind.HUD -> Box(
                                    Modifier.size(side * 0.88f)
                                        .border(1.dp, accent.copy(alpha = 0.5f), CutCornerShape(14.dp))
                                        .padding(8.dp).goldCorners(accent, len = 26.dp).clip(CutCornerShape(8.dp))
                                ) { MediaThumbnailBox(item, Modifier.fillMaxSize(), 0, 512) }
                                PlayerKind.WIDE -> Box(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(12.dp))) {
                                    MediaThumbnailBox(item, Modifier.fillMaxSize(), 0, 512)
                                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
                                }
                                PlayerKind.CIRCLE -> Box(
                                    Modifier.size(side * 0.86f)
                                        .shadow(18.dp, CircleShape, ambientColor = accent, spotColor = accent)
                                        .clip(CircleShape)
                                        .border(3.dp, Brush.sweepGradient(listOf(accent, spider.secondary, accent)), CircleShape)
                                        .padding(7.dp).clip(CircleShape)
                                ) { MediaThumbnailBox(item, Modifier.fillMaxSize(), 400, 512) }
                                PlayerKind.SQUARE -> Box(
                                    Modifier.size(side * 0.9f).shadow(16.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp))
                                ) { MediaThumbnailBox(item, Modifier.fillMaxSize(), 22, 512) }
                                PlayerKind.BLUR, PlayerKind.COVER -> {
                                    val radius = when (theme) { SpiderLayoutTheme.OCEAN_ABYSS -> 40.dp; SpiderLayoutTheme.LAVENDER_GLASS -> 36.dp; else -> 28.dp }
                                    Box(contentAlignment = Alignment.Center) {
                                        if (!spider.saver && !spider.amoled && theme != SpiderLayoutTheme.CINEMA_DARK) {
                                            Box(
                                                Modifier.size(side)
                                                    .graphicsLayer { val sc = if (isPlaying) 0.94f + 0.08f * abs(sin(halo.value * 2 * PI.toFloat() / 2f)) else 0.96f; scaleX = sc; scaleY = sc }
                                                    .clip(RoundedCornerShape(34.dp))
                                                    .background(Brush.radialGradient(listOf(palette.primaryGlow.copy(alpha = 0.35f), Color.Transparent)))
                                            )
                                        }
                                        GlassCard(Modifier.size(side * 0.86f), cornerRadius = radius, fillAlpha = 0.16f) {
                                            MediaThumbnailBox(item, Modifier.fillMaxSize(), radius.value.toInt(), 512)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // العنوان (محاذاة ونمط حسب الثيم)
                    Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (startAlign) Alignment.Start else Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (theme == SpiderLayoutTheme.MIDNIGHT_GOLD) Text("◆ ━━━━━ ◆", color = accent, fontSize = 11.sp, letterSpacing = 2.sp)
                        if (theme == SpiderLayoutTheme.CYBER_DECK) Text("◢ NOW PLAYING // ${if (isPlaying) "LIVE" else "HOLD"}", color = accent, fontSize = 10.sp, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), horizontalAlignment = if (startAlign) Alignment.Start else Alignment.CenterHorizontally) {
                                Text(
                                    item.title, color = Color.White, fontSize = if (startAlign) 24.sp else 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                                    modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE), fontFamily = titleFont,
                                    textAlign = if (startAlign) TextAlign.Start else TextAlign.Center
                                )
                                Text(
                                    item.subtitle, color = Color.White.copy(alpha = 0.72f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(), textAlign = if (startAlign) TextAlign.Start else TextAlign.Center, fontFamily = titleFont
                                )
                            }
                            if (startAlign) {
                                IconButton(onClick = onToggleFavorite) {
                                    Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة", tint = if (isFavorite) accent else Color.White, modifier = Modifier.size(26.dp))
                                }
                            }
                        }
                        if (theme == SpiderLayoutTheme.MIDNIGHT_GOLD) Text("◆ ━━━━━ ◆", color = accent, fontSize = 11.sp, letterSpacing = 2.sp)
                    }

                    // شريط التقديم + التحكم (بلا صناديق)
                    Spacer(Modifier.height(if (compact) 2.dp else 6.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Column(Modifier.fillMaxWidth()) {
                            ThemedSeekBar(frac, { exoPlayer.seekTo((it * safeDuration).toLong()) }, seed = seedVal)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween) {
                                Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                                Text(formatDuration(duration), color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(if (compact) 0.dp else 4.dp))
                            AudioControls(exoPlayer, shuffle, repeat, isPlaying, onPrevious, onNext, playSize = if (compact) 56.dp else 64.dp, compact = false, onQueue = onOpenQueue)
                        }
                    }

                    // سطر الكلمات الحالي
                    val curLine = lyrics.lastOrNull { it.timeMs <= currentPos + lrcOffsetMs }?.text
                    if (!curLine.isNullOrBlank()) {
                        Text(curLine, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).basicMarquee(iterations = Int.MAX_VALUE))
                    }
                    // الأدوات
                    Spacer(Modifier.height(if (compact) 0.dp else 4.dp))
                    val extraTools = if (onDownload != null) listOf(ToolItem(Icons.Rounded.Download, "تحميل", null, false, SpiderCyan, onDownload)) else emptyList()
                    AudioToolsRow(
                        labeled = theme.nav == NavKind.NOIR_DOCK,
                        tools = extraTools + listOf(
                            ToolItem(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة", null, isFavorite, null, onToggleFavorite),
                            ToolItem(Icons.Rounded.Lyrics, "كلمات", null, showLyrics, null) { showLyrics = !showLyrics },
                            ToolItem(Icons.Rounded.QueueMusic, "القائمة", null, false, null, onOpenQueue),
                            ToolItem(Icons.Rounded.GraphicEq, "معادل", null, false, SpiderCyan, onOpenEqualizer),
                            ToolItem(Icons.Rounded.Timer, "نوم", null, sleepRemainingMin != null, null, onOpenSleepTimer),
                            ToolItem(null, "سرعة", "${speed}x", false, SpiderCyan) {
                                if (duration > 20 * 60_000L) {
                                    // وضع الكتب الصوتية: خطوة دقيقة 0.05x
                                    val next = (Math.round((speed + 0.05f) * 100f) / 100f)
                                    onSpeedChange(if (next > 2.0f) 0.75f else next)
                                } else onSpeedChange(if (speed == 1.0f) 1.25f else if (speed == 1.25f) 1.5f else 1.0f)
                            }
                        )
                    )
                    if (!compact) {
                        if (theme == SpiderLayoutTheme.CLASSIC_VINYL && screenH > 760.dp) {
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                VuMeter(isPlaying, Modifier.size(width = 130.dp, height = 52.dp), 1)
                                VuMeter(isPlaying, Modifier.size(width = 130.dp, height = 52.dp), 5)
                            }
                        } else if (theme.player != PlayerKind.VINYL && screenH > 700.dp) {
                            LiveVisualizer(isPlaying, Modifier.fillMaxWidth().padding(top = 2.dp).height(28.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}


/** يستخرج اللون السائد من غلاف الأغنية (لتدرج الخلفية الديناميكي). */
@Composable
fun rememberCoverColor(item: MediaItemModel): Color? {
    val context = LocalContext.current
    var color by remember(item.uniqueKey) { mutableStateOf<Color?>(null) }
    LaunchedEffect(item.uniqueKey, item.customCoverPath) {
        val model: Any? = if (item.customCoverPath != null) java.io.File(item.customCoverPath) else item.albumArtUri
        if (model != null) {
            color = withContext(Dispatchers.IO) {
                runCatching {
                    val req = coil.request.ImageRequest.Builder(context).data(model).size(32, 32).allowHardware(false).build()
                    val bmp = (context.imageLoader.execute(req).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        ?: return@runCatching null
                    var r = 0f; var g = 0f; var b = 0f; var wSum = 0f
                    val hsv = FloatArray(3)
                    for (x in 0 until bmp.width step 2) for (y in 0 until bmp.height step 2) {
                        val p = bmp.getPixel(x, y)
                        android.graphics.Color.colorToHSV(p, hsv)
                        val w = 0.2f + hsv[1] * hsv[2]            // الألوان الزاهية أثقل وزناً
                        r += android.graphics.Color.red(p) * w; g += android.graphics.Color.green(p) * w
                        b += android.graphics.Color.blue(p) * w; wSum += w
                    }
                    if (wSum <= 0f) return@runCatching null
                    android.graphics.Color.RGBToHSV((r / wSum).toInt(), (g / wSum).toInt(), (b / wSum).toInt(), hsv)
                    hsv[1] = hsv[1].coerceAtLeast(0.45f); hsv[2] = hsv[2].coerceIn(0.35f, 0.72f)
                    Color(android.graphics.Color.HSVToColor(hsv))
                }.getOrNull()
            }
        }
    }
    return color
}


/** وضع MV: الفيديو يملأ الشاشة (عمودي أو أفقي) مع أزرار فوقه كما في تصميم المشغل. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MvFullView(
    exoPlayer: ExoPlayer, item: MediaItemModel, frac: Float, currentPos: Long, duration: Long, safeDuration: Long,
    isPlaying: Boolean, isFavorite: Boolean, onToggleFavorite: () -> Unit, onToggleMv: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onOpenQueue: () -> Unit, onClose: () -> Unit
) {
    val accent = LocalSpider.current.primary
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                    player = exoPlayer; useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            update = { it.player = exoPlayer },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize()
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
        Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "تصغير", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Column(Modifier.weight(1f)) {
                Text(item.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, softWrap = false, modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE))
                Text(item.subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1)
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp).widthIn(max = 820.dp).fillMaxWidth()) {
                ThemedSeekBar(frac, { exoPlayer.seekTo((it * safeDuration).toLong()) }, kind = SeekKind.LINE)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(formatDuration(currentPos), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                    Text(formatDuration(duration), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallIconBtn(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة", if (isFavorite) accent else Color.White, onClick = onToggleFavorite)
                    Box(Modifier.clip(RoundedCornerShape(8.dp)).border(1.5.dp, Color.White, RoundedCornerShape(8.dp)).clickable { onToggleMv() }.padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("MV", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    SmallIconBtn(Icons.Rounded.QueueMusic, "القائمة", Color.White, onClick = onOpenQueue)
                    SmallIconBtn(Icons.Rounded.SkipPrevious, "السابق", Color.White, size = 46.dp, iconSize = 32.dp, onClick = onPrevious)
                    ThemedPlayButton(isPlaying = isPlaying, onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }, size = 54.dp)
                    SmallIconBtn(Icons.Rounded.SkipNext, "التالي", Color.White, size = 46.dp, iconSize = 32.dp, onClick = onNext)
                }
            }
        }
    }
}
