@file:kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.rtedtt.spiderplay

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyRow
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import android.view.LayoutInflater
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.lazy.itemsIndexed
import coil.compose.AsyncImage


/** تقدير حجم البيانات التقريبي لمقطع صوتي بجودة معيّنة. */
fun approxSizeText(durationMs: Long, kbps: Int): String {
    val mb = durationMs / 1000.0 * kbps / 8.0 / 1024.0
    return String.format(java.util.Locale.US, "~%.1f MB", mb)
}

/**
 * تبويب «أونلاين»: بحث يوتيوب + بث صوت فقط + تحميل مباشر.
 * يتبع هوية الثيم الحالي (GlassCard + LocalSpider).
 */
@Composable
fun OnlineMusicScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    results: List<OnlineTrack>,
    loading: Boolean,
    error: String?,
    offline: Boolean,
    history: List<String>,
    onClearHistory: () -> Unit,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, Float>,
    playingId: String?,
    kbps: Int,
    onPlay: (OnlineTrack) -> Unit,
    onDownload: (OnlineTrack) -> Unit,
    onGoLibrary: () -> Unit,
    onClose: () -> Unit
) {
    val s = LocalSpider.current
    val keyboard = LocalSoftwareKeyboardController.current
    ThemedBackground(s.primary, s.secondary) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "رجوع", tint = Color.White, modifier = Modifier.size(30.dp)) }
                Text("أونلاين ☁️", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("صوت فقط • يوفّر الباقة", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
            }
            // شريط البحث
            GlassCard(Modifier.fillMaxWidth().padding(top = 6.dp), cornerRadius = 26.dp, fillAlpha = 0.2f) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = s.primary)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f).heightIn(min = 46.dp), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("ابحث عن أغنية أو فنان…", color = Color.White.copy(alpha = 0.45f), fontSize = 15.sp)
                        BasicTextField(
                            value = query, onValueChange = onQueryChange, singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                            cursorBrush = SolidColor(s.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch(query) }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Rounded.Close, "مسح", tint = Color.White.copy(alpha = 0.7f)) }
                    IconButton(onClick = { keyboard?.hide(); onSearch(query) }) { Icon(Icons.Rounded.ArrowBack, "بحث", tint = s.primary) }
                }
            }
            // سجل البحث
            if (history.isNotEmpty() && results.isEmpty() && !loading) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("آخر عمليات البحث", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearHistory) { Text("مسح السجل", color = s.primary, fontSize = 12.sp) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    history.forEach { h -> GlassCategoryPill("🕒 $h", false) { onQueryChange(h); onSearch(h) } }
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                offline -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Rounded.WifiOff, null, tint = s.primary, modifier = Modifier.size(64.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("لا يوجد اتصال بالإنترنت", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("الأغاني المحمّلة تعمل بدون إنترنت من المكتبة", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onGoLibrary, colors = ButtonDefaults.buttonColors(containerColor = s.primary)) { Text("الانتقال للمكتبة الأوفلاين", color = Color.White) }
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = { onSearch(query) }) { Text("إعادة المحاولة", color = s.primary) }
                    }
                }
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = s.primary) }
                error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Rounded.ErrorOutline, null, tint = Color(0xFFFFB347), modifier = Modifier.size(56.dp))
                        Text(error, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                        TextButton(onClick = { onSearch(query) }) { Text("إعادة المحاولة", color = s.primary) }
                    }
                }
                results.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Rounded.Cloud, null, tint = s.primary.copy(alpha = 0.8f), modifier = Modifier.size(64.dp))
                        Text("ابحث وشغّل مباشرةً", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        Text("البث صوت فقط لتوفير الإنترنت، ويمكنك تحميل أي أغنية لتعمل أوفلاين.", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("عمرو دياب", "أم كلثوم", "Lofi").forEach { q -> GlassCategoryPill(q, false) { onQueryChange(q); onSearch(q) } }
                        }
                    }
                }
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(results, key = { it.videoId }) { t ->
                        val prog = downloadProgress[t.videoId]
                        val done = downloadedIds.contains(t.videoId)
                        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, fillAlpha = 0.16f, highlight = playingId == t.videoId, onClick = { onPlay(t) }) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))) {
                                    AsyncImage(model = t.thumbnailUrl, contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    Box(Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 4.dp, vertical = 1.dp)) {
                                        Text(t.durationText, color = Color.White, fontSize = 9.sp)
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(t.title, color = if (playingId == t.videoId) s.primary else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${t.channel} • ${approxSizeText(t.durationMs, kbps)}", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                // تشغيل فوري
                                IconButton(onClick = { onPlay(t) }) { Icon(Icons.Rounded.PlayCircleFilled, "تشغيل", tint = s.primary, modifier = Modifier.size(34.dp)) }
                                // تحميل: زر ← دائرة تقدم ← ✓
                                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                    when {
                                        done -> Icon(Icons.Rounded.CheckCircle, "محمّل", tint = Color(0xFF4ADE80), modifier = Modifier.size(28.dp))
                                        prog != null -> {
                                            CircularProgressIndicator(progress = { prog.coerceIn(0.02f, 1f) }, color = s.primary, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
                                            Text("${(prog * 100).toInt()}", color = Color.White, fontSize = 8.sp)
                                        }
                                        else -> IconButton(onClick = { onDownload(t) }) { Icon(Icons.Rounded.Download, "تحميل", tint = Color.White, modifier = Modifier.size(26.dp)) }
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

// ───────────────────────── شورتس: خلاصة عمودية على طريقة تيك توك ─────────────────────────

/**
 * فيديوهات الجوال الطولية تُعرض في صفحة تمرير عمودي: اسحب للتالي، اضغط للإيقاف، نقرتان للإعجاب (المفضلة).
 * يعتمد على المشغل الرئيسي (قائمة الشورتس) مع تكرار المقطع الواحد.
 */
@kotlin.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun ShortsScreen(
    items: List<MediaItemModel>,
    exoPlayer: ExoPlayer,
    isPlaying: Boolean,
    currentPos: Long,
    duration: Long,
    favorites: Set<String>,
    onFav: (MediaItemModel) -> Unit,
    onClose: () -> Unit
) {
    val s = LocalSpider.current
    val haptic = rememberHaptic()
    val pager = rememberPagerState(
        initialPage = exoPlayer.currentMediaItemIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size }
    )
    var muted by remember { mutableStateOf(false) }
    var heartPulse by remember { mutableIntStateOf(0) }
    LaunchedEffect(pager.settledPage) {
        if (exoPlayer.currentMediaItemIndex != pager.settledPage && pager.settledPage < exoPlayer.mediaItemCount) {
            exoPlayer.seekTo(pager.settledPage, 0L)
        }
        exoPlayer.play()
    }
    LaunchedEffect(muted) { exoPlayer.volume = if (muted) 0f else 1f }
    DisposableEffect(Unit) { onDispose { exoPlayer.volume = 1f } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val m = items[page]
            val active = page == pager.settledPage
            Box(
                Modifier.fillMaxSize().pointerInput(page) {
                    detectTapGestures(
                        onTap = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        onDoubleTap = { if (!favorites.contains(m.uniqueKey)) onFav(m); heartPulse++; haptic() }
                    )
                }
            ) {
                if (active) {
                    AndroidView(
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
                } else {
                    MediaThumbnailBox(m, Modifier.fillMaxSize(), 0, 512)
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
                if (active && !isPlaying) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.Center).size(84.dp))
                }
                // معلومات المقطع
                Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, end = 84.dp, bottom = 26.dp)) {
                    Text(m.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${m.folderName} • ${formatDuration(m.durationMs)}", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1)
                }
                // أزرار جانبية
                Column(
                    Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 10.dp, bottom = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val fav = favorites.contains(m.uniqueKey)
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { onFav(m); haptic() }, contentAlignment = Alignment.Center) {
                        Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "إعجاب", tint = if (fav) s.primary else Color.White, modifier = Modifier.size(28.dp))
                    }
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { muted = !muted }, contentAlignment = Alignment.Center) {
                        Icon(if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, "الصوت", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                }
            }
        }
        // شريط علوي + تقدم
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "رجوع", tint = Color.White, modifier = Modifier.size(32.dp)) }
            Text("شورتس", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            Text("${pager.settledPage + 1}/${items.size}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(end = 10.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().height(3.dp).background(Color.White.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth((currentPos.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f)).fillMaxHeight().background(s.primary))
        }
    }
}
