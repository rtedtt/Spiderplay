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
fun MediaThumbnailBox(item: MediaItemModel, modifier: Modifier = Modifier, cornerRadius: Int = 16, px: Int = 200) {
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
            val request = remember(model, px) {
                ImageRequest.Builder(context).data(model).size(px, px).build()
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
