package com.rtedtt.spiderplay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ───────────────────────── الثيمات واللهجات اللونية ─────────────────────────

enum class SpiderLayoutTheme(val title: String, val tagline: String, val emoji: String) {
    VISION_GLASS("زجاجي visionOS", "بطاقات عائمة شفافة + كبسولة سفلية + هالة الغلاف", "🪟"),
    CYBER_DECK("سطح سايبربانك HUD", "زوايا مقصوصة + شريط قياسات + قيادة أوامر سفلية", "🤖"),
    CLASSIC_VINYL("استوديو كلاسيك", "رَف أجهزة خشبي + مشغل أسطوانات دائم + عدّاد VU", "📻"),
    CINEMA_DARK("سينما OLED", "أسود كامل + ملصقات عريضة + صفوف أفقية", "🎬")
}

enum class AccentOption(val label: String, val primary: Color, val secondary: Color) {
    SPIDER_CRIMSON("Spider Crimson", Color(0xFFE63946), Color(0xFFFF7B00)),
    CYBER_BLUE("Cyber Blue", Color(0xFF38BDF8), Color(0xFF818CF8)),
    NEON_PURPLE("Neon Purple", Color(0xFFA855F7), Color(0xFFEC4899)),
    ROYAL_GOLD("Royal Gold", Color(0xFFF5B301), Color(0xFFFF8A00)),
    EMERALD_GREEN("Emerald Green", Color(0xFF10B981), Color(0xFF06B6D4))
}

data class SpiderSettings(
    val theme: SpiderLayoutTheme = SpiderLayoutTheme.VISION_GLASS,
    val accent: AccentOption = AccentOption.SPIDER_CRIMSON,
    val saver: Boolean = false,          // الحالة الفعلية (يدوي أو بطارية < 20%)
    val haptics: Boolean = true
) {
    val primary: Color get() = accent.primary
    val secondary: Color get() = accent.secondary
}

val LocalSpider = staticCompositionLocalOf { SpiderSettings() }

// ───────────────────────── الاهتزاز ─────────────────────────

@Composable
fun rememberHaptic(): () -> Unit {
    val view = LocalView.current
    val enabled = LocalSpider.current.haptics
    return remember(view, enabled) {
        val f: () -> Unit = {
            if (enabled) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        f
    }
}

// ───────────────────────── البطارية ─────────────────────────

data class BatteryInfo(val level: Int, val charging: Boolean)

fun parseBattery(i: Intent?): BatteryInfo {
    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) level * 100 / scale else 100
    val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    return BatteryInfo(pct, charging)
}

@Composable
fun rememberBatteryInfo(): State<BatteryInfo> {
    val ctx = LocalContext.current
    val state = remember {
        mutableStateOf(parseBattery(ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))))
    }
    DisposableEffect(ctx) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                state.value = parseBattery(intent)
            }
        }
        ContextCompat.registerReceiver(
            ctx, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { ctx.unregisterReceiver(receiver) } }
    }
    return state
}

fun freeStorageText(): String = runCatching {
    val st = StatFs(Environment.getExternalStorageDirectory().absolutePath)
    formatSize(st.availableBytes)
}.getOrDefault("--")

// ───────────────────────── أشكال وخلفيات ─────────────────────────

fun themeShape(theme: SpiderLayoutTheme, radius: Dp): Shape = when (theme) {
    SpiderLayoutTheme.VISION_GLASS -> RoundedCornerShape(radius)
    SpiderLayoutTheme.CYBER_DECK -> CutCornerShape(
        topStart = radius * 0.6f, topEnd = 0.dp, bottomEnd = radius * 0.6f, bottomStart = 0.dp
    )
    SpiderLayoutTheme.CLASSIC_VINYL -> RoundedCornerShape(minOf(radius, 8.dp))
    SpiderLayoutTheme.CINEMA_DARK -> RoundedCornerShape(minOf(radius, 12.dp))
}

@Composable
fun rememberPhase(active: Boolean, periodMs: Int = 1800): State<Float> {
    val saver = LocalSpider.current.saver
    if (!active || saver) return remember { mutableFloatStateOf(0f) }
    val t = rememberInfiniteTransition(label = "phase")
    return t.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing)),
        label = "phaseValue"
    )
}

fun barLevel(index: Int, phase: Float): Float {
    val a = abs(sin(2.0 * PI * (phase * (1 + index % 3)) + index * 1.7)).toFloat()
    val b = abs(cos(2.0 * PI * phase * 2 + index * 0.9)).toFloat()
    return (0.18f + 0.55f * a + 0.27f * b).coerceIn(0.08f, 1f)
}

@Composable
fun ThemedBackground(
    primary: Color,
    secondary: Color,
    content: @Composable BoxScope.() -> Unit
) {
    val s = LocalSpider.current
    when (s.theme) {
        SpiderLayoutTheme.VISION_GLASS -> GlassAmbientBackground(primary, secondary, content)
        SpiderLayoutTheme.CYBER_DECK -> Box(
            Modifier.fillMaxSize().background(Color(0xFF04060C))
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val step = 30.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    drawLine(s.primary.copy(alpha = 0.07f), Offset(x, 0f), Offset(x, size.height), 1f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(s.primary.copy(alpha = 0.07f), Offset(0f, y), Offset(size.width, y), 1f)
                    y += step
                }
                if (!s.saver) {
                    var sy = 0f
                    while (sy < size.height) {
                        drawLine(Color.White.copy(alpha = 0.025f), Offset(0f, sy), Offset(size.width, sy), 1f)
                        sy += 4.dp.toPx()
                    }
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(s.primary.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.9f, 0f), radius = size.width * 0.8f
                    ),
                    radius = size.width * 0.8f, center = Offset(size.width * 0.9f, 0f)
                )
            }
            content()
        }
        SpiderLayoutTheme.CLASSIC_VINYL -> Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xFF2E1E12), Color(0xFF1B1109), Color(0xFF0F0905)))
            )
        ) {
            Canvas(Modifier.fillMaxSize()) {
                var x = 0f
                var i = 0
                while (x < size.width) {
                    val a = 0.03f + 0.04f * abs(sin(i * 1.37f))
                    drawLine(Color(0xFFB07A3A).copy(alpha = a), Offset(x, 0f), Offset(x, size.height), 1.5f)
                    x += 7.dp.toPx(); i++
                }
            }
            content()
        }
        SpiderLayoutTheme.CINEMA_DARK -> Box(Modifier.fillMaxSize().background(Color(0xFF000000)), content = content)
    }
}

// ───────────────────────── عناصر خاصة بكل ثيم ─────────────────────────

@Composable
fun TelemetryBar(fileCount: Int, freeStorage: String, battery: BatteryInfo, modifier: Modifier = Modifier) {
    val s = LocalSpider.current
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "b"
    )
    val dot = if (s.saver) 1f else blink
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(themeShape(s.theme, 14.dp))
            .background(Color(0xFF0A0F1A))
            .border(1.dp, s.primary.copy(alpha = 0.6f), themeShape(s.theme, 14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(s.primary.copy(alpha = dot)))
        Text("FILES $fileCount", color = s.primary, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text("FREE $freeStorage", color = s.secondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(
            "BAT ${battery.level}%${if (battery.charging) " ⚡" else ""}",
            color = if (battery.level < 20 && !battery.charging) Color(0xFFFF4D4D) else Color(0xFF7CFFB2),
            fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold
        )
    }
}

/** عدّاد VU تناظري كلاسيكي. */
@Composable
fun VuMeter(isPlaying: Boolean, modifier: Modifier = Modifier, seed: Int = 0) {
    val phase by rememberPhase(isPlaying, 1400)
    val level = if (isPlaying) barLevel(seed, phase) else 0.04f
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFFF3E3B8), Color(0xFFD9BE7C))),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx())
        )
        val pivot = Offset(w / 2f, h * 1.05f)
        val r = h * 0.95f
        for (i in 0..10) {
            val ang = (-50f + i * 10f) * (PI.toFloat() / 180f)
            val inner = r * 0.82f
            drawLine(
                if (i >= 8) Color(0xFFB3261E) else Color(0xFF3A2A12),
                Offset(pivot.x + sin(ang) * inner, pivot.y - cos(ang) * inner),
                Offset(pivot.x + sin(ang) * r, pivot.y - cos(ang) * r),
                if (i % 5 == 0) 2.5f else 1.5f
            )
        }
        val na = (-50f + level * 100f) * (PI.toFloat() / 180f)
        drawLine(
            Color(0xFF1A1A1A),
            pivot,
            Offset(pivot.x + sin(na) * r * 0.97f, pivot.y - cos(na) * r * 0.97f),
            2.5f
        )
        drawCircle(Color(0xFF1A1A1A), 5.dp.toPx(), Offset(pivot.x, h))
    }
}

/** المشغل المصغر الدائم أعلى الشاشة في ثيم الاستوديو الكلاسيكي. */
@Composable
fun MiniTurntableDeck(
    item: MediaItemModel?,
    isPlaying: Boolean,
    progress: Float,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalSpider.current
    val spin = rememberPhase(isPlaying, 4500)
    val armAngle by animateFloatAsState(if (isPlaying) 24f else 4f, tween(600), label = "arm")
    val shape = themeShape(s.theme, 14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF4A3220), Color(0xFF2A1A0E))))
            .border(2.dp, Brush.verticalGradient(listOf(Color(0xFFD4B06A), Color(0xFF6B4A22))), shape)
            .clickable { onOpen() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin.value * 360f }) {
                drawCircle(Brush.radialGradient(listOf(Color(0xFF1C1C1C), Color(0xFF050505), Color(0xFF1C1C1C))))
                listOf(0.92f, 0.8f, 0.68f, 0.56f).forEach {
                    drawCircle(Color.White.copy(alpha = 0.07f), size.minDimension / 2f * it, style = Stroke(1.2f))
                }
                drawCircle(Color(0xFFD4B06A), size.minDimension * 0.18f)
                drawCircle(Color(0xFF111111), size.minDimension * 0.03f)
            }
            Canvas(Modifier.fillMaxSize().rotate(armAngle)) {
                drawLine(Color(0xFFC9C9C9), Offset(size.width * 0.9f, size.height * 0.05f), Offset(size.width * 0.55f, size.height * 0.5f), 4f)
                drawCircle(Color(0xFF8A8A8A), 5.dp.toPx(), Offset(size.width * 0.9f, size.height * 0.05f))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item?.title ?: "ضع إبرة الأسطوانة 🎵",
                color = Color(0xFFF3E3B8), fontWeight = FontWeight.Bold, fontSize = 14.sp,
                maxLines = 1, modifier = Modifier.basicMarquee()
            )
            Text(
                item?.subtitle ?: "اختر أي ملف من الرف بالأسفل",
                color = Color(0xFFF3E3B8).copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                VuMeter(isPlaying, Modifier.size(width = 74.dp, height = 36.dp), 1)
                Spacer(Modifier.width(6.dp))
                VuMeter(isPlaying, Modifier.size(width = 74.dp, height = 36.dp), 4)
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = Color(0xFFD4B06A), trackColor = Color.Black.copy(alpha = 0.4f)
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(8.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFE0E0E0), Color(0xFF8C8C8C))))
                .clickable { onToggle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null, tint = Color(0xFF1B1109), modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
fun NewBadge(modifier: Modifier = Modifier) {
    val s = LocalSpider.current
    val glow by rememberInfiniteTransition(label = "newGlow").animateFloat(
        0.55f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "g"
    )
    Box(
        modifier
            .clip(CircleShape)
            .background(s.primary.copy(alpha = if (s.saver) 0.9f else glow))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text("NEW", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val s = LocalSpider.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (s.theme == SpiderLayoutTheme.CYBER_DECK) {
            Box(Modifier.width(4.dp).height(16.dp).background(s.primary))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            color = if (s.theme == SpiderLayoutTheme.CLASSIC_VINYL) Color(0xFFF3E3B8) else Color.White,
            fontSize = if (s.theme == SpiderLayoutTheme.CINEMA_DARK) 19.sp else 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = if (s.theme == SpiderLayoutTheme.CYBER_DECK) FontFamily.Monospace else FontFamily.Default
        )
    }
}

// ───────────────────────── شريط التنقل السفلي (لكل ثيم شكل) ─────────────────────────

private val navItems = listOf(
    Icons.Rounded.Home to "الرئيسية",
    Icons.Rounded.Movie to "فيديو",
    Icons.Rounded.MusicNote to "موسيقى",
    Icons.Rounded.Folder to "المجلدات",
    Icons.Rounded.Apps to "الأدوات"
)

@Composable
fun ThemedBottomBar(selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val s = LocalSpider.current
    val haptic = rememberHaptic()
    when (s.theme) {
        SpiderLayoutTheme.VISION_GLASS -> GlassCard(
            modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().height(58.dp),
            cornerRadius = 29.dp, fillAlpha = 0.25f, solidBackdrop = true
        ) {
            Row(Modifier.fillMaxSize(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                navItems.forEachIndexed { idx, p ->
                    IconButton(onClick = { haptic(); onSelect(idx) }) {
                        Icon(
                            p.first, p.second,
                            tint = if (selectedIndex == idx) s.primary else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(if (selectedIndex == idx) 28.dp else 24.dp)
                        )
                    }
                }
            }
        }
        SpiderLayoutTheme.CYBER_DECK -> Row(
            modifier = modifier.fillMaxWidth().background(Color(0xFF070B14))
                .border(1.dp, s.primary.copy(alpha = 0.5f))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            navItems.forEachIndexed { idx, p ->
                val active = selectedIndex == idx
                Column(
                    Modifier.weight(1f).padding(horizontal = 3.dp)
                        .clip(CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp))
                        .background(if (active) s.primary.copy(alpha = 0.18f) else Color.Transparent)
                        .border(1.dp, if (active) s.primary else Color.White.copy(alpha = 0.1f), CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp))
                        .clickable { haptic(); onSelect(idx) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(p.first, p.second, tint = if (active) s.primary else Color.White.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                    Text(p.second, color = if (active) s.primary else Color.White.copy(alpha = 0.55f), fontSize = 9.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                }
            }
        }
        SpiderLayoutTheme.CLASSIC_VINYL -> Row(
            modifier = modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFF5A3D24), Color(0xFF2A1A0E))))
                .border(1.dp, Color(0xFFD4B06A).copy(alpha = 0.6f))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            navItems.forEachIndexed { idx, p ->
                val active = selectedIndex == idx
                Column(
                    Modifier.weight(1f).clickable { haptic(); onSelect(idx) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(width = 34.dp, height = 7.dp).clip(CircleShape)
                            .background(if (active) Color(0xFFFFB347) else Color(0xFF3A2A18))
                            .border(1.dp, Color(0xFF8B6A3A), CircleShape)
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier.size(width = 44.dp, height = 28.dp).clip(RoundedCornerShape(5.dp))
                            .background(
                                Brush.verticalGradient(
                                    if (active) listOf(Color(0xFF8C8C8C), Color(0xFFD8D8D8)) else listOf(Color(0xFFE6E6E6), Color(0xFF8E8E8E))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) { Icon(p.first, p.second, tint = Color(0xFF2A1A0E), modifier = Modifier.size(18.dp)) }
                    Text(p.second, color = Color(0xFFF3E3B8), fontSize = 9.sp, maxLines = 1)
                }
            }
        }
        SpiderLayoutTheme.CINEMA_DARK -> Row(
            modifier = modifier.fillMaxWidth().background(Color.Black)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            navItems.forEachIndexed { idx, p ->
                val active = selectedIndex == idx
                Column(
                    Modifier.weight(1f).clickable { haptic(); onSelect(idx) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(p.first, p.second, tint = if (active) Color.White else Color.White.copy(alpha = 0.45f), modifier = Modifier.size(22.dp))
                    if (active) Text(p.second, color = Color.White, fontSize = 10.sp)
                }
            }
        }
    }
}

// ───────────────────────── صفوف وبطاقات الميديا ─────────────────────────

@Composable
fun ThemedMediaRow(
    item: MediaItemModel,
    isFav: Boolean,
    isSelected: Boolean,
    playCount: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFav: () -> Unit,
    onMore: () -> Unit
) {
    val s = LocalSpider.current
    val classic = s.theme == SpiderLayoutTheme.CLASSIC_VINYL
    val cyber = s.theme == SpiderLayoutTheme.CYBER_DECK
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        fillAlpha = 0.08f,
        highlight = isSelected,
        onClick = onClick,
        onLongClick = onLongClick
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cyber) {
                Box(Modifier.width(3.dp).height(46.dp).background(s.primary))
                Spacer(Modifier.width(8.dp))
            }
            Box {
                MediaThumbnailBox(item, Modifier.size(56.dp), if (cyber) 4 else 14)
                if (isSelected) {
                    Box(
                        Modifier.matchParentSize().background(s.primary.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.CheckCircle, null, tint = Color.White) }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        color = if (classic) Color(0xFFF3E3B8) else Color.White,
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                        fontFamily = if (cyber) FontFamily.Monospace else FontFamily.Default
                    )
                    if (item.isNew()) {
                        Spacer(Modifier.width(6.dp))
                        NewBadge()
                    }
                }
                Spacer(Modifier.height(4.dp))
                val extra = if (playCount > 0) " • 🔥$playCount" else ""
                Text(
                    "${item.subtitle} • ${formatDuration(item.durationMs)}$extra",
                    color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onFav, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "مفضلة",
                    tint = if (isFav) s.primary else Color.White.copy(alpha = 0.55f), modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = onMore, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.MoreVert, "المزيد", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
fun ThemedGridCard(
    item: MediaItemModel,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalSpider.current
    val cinema = s.theme == SpiderLayoutTheme.CINEMA_DARK
    GlassCard(
        modifier = modifier.height(if (cinema) 235.dp else 185.dp),
        cornerRadius = 20.dp, highlight = isSelected,
        onClick = onClick, onLongClick = onLongClick
    ) {
        Box(Modifier.fillMaxSize()) {
            MediaThumbnailBox(item, Modifier.fillMaxSize(), if (s.theme == SpiderLayoutTheme.CYBER_DECK) 2 else 20)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.05f), Color.Black.copy(alpha = 0.88f)))
                )
            )
            if (item.isNew()) NewBadge(Modifier.align(Alignment.TopStart).padding(8.dp))
            if (isSelected) Icon(
                Icons.Rounded.CheckCircle, null, tint = s.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp)
            )
            Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatDuration(item.durationMs), color = s.secondary, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun CarouselRow(
    title: String,
    items: List<MediaItemModel>,
    selectedKeys: Set<String>,
    wide: Boolean,
    onClick: (MediaItemModel) -> Unit,
    onLongClick: (MediaItemModel) -> Unit
) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(title)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { "car_${title}_${it.uniqueKey}" }) { m ->
                GlassCard(
                    modifier = Modifier.width(if (wide) 250.dp else 132.dp).height(if (wide) 140.dp else 195.dp),
                    cornerRadius = 14.dp, highlight = selectedKeys.contains(m.uniqueKey),
                    onClick = { onClick(m) }, onLongClick = { onLongClick(m) }
                ) {
                    Box(Modifier.fillMaxSize()) {
                        MediaThumbnailBox(m, Modifier.fillMaxSize(), 12)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
                        if (m.isNew()) NewBadge(Modifier.align(Alignment.TopStart).padding(6.dp))
                        Text(
                            m.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FeaturedHero(
    item: MediaItemModel,
    onPlay: () -> Unit,
    onMv: () -> Unit
) {
    val s = LocalSpider.current
    val cinema = s.theme == SpiderLayoutTheme.CINEMA_DARK
    GlassCard(
        modifier = Modifier.fillMaxWidth().height(if (cinema) 230.dp else 205.dp),
        cornerRadius = 26.dp, onClick = onPlay
    ) {
        Box(Modifier.fillMaxSize()) {
            MediaThumbnailBox(item, Modifier.fillMaxSize(), if (s.theme == SpiderLayoutTheme.CYBER_DECK) 2 else 26)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.88f)))))
            Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                Box(Modifier.clip(CircleShape).background(s.primary.copy(alpha = 0.9f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(if (item.isVideo) "🔥 فيديو مميز" else "🎵 مقطع مميز", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Text(item.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.basicMarquee())
                Text("${item.subtitle} • ${formatDuration(item.durationMs)}", color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, maxLines = 1)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.clip(CircleShape).background(Color.White).clickable { onPlay() }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color(0xFF111318), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("تشغيل الآن", color = Color(0xFF111318), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    if (item.isVideo) {
                        Box(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).clickable { onMv() }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            Text("🎬 وضع MV", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * أقسام الصفحة الرئيسية التي تتغير بالكامل حسب الثيم:
 *  - Vision:  بطاقة مميزة + صف أحدث الفيديوهات
 *  - Cyber:   شريط قياسات HUD + بطاقة مقصوصة + صف أحدث الفيديوهات
 *  - Classic: مشغل أسطوانات دائم بالأعلى + رف الملفات
 *  - Cinema:  بطاقة عريضة + صفوف أفقية على طريقة Netflix
 */
fun LazyListScope.themedHomeSections(
    theme: SpiderLayoutTheme,
    visible: List<MediaItemModel>,
    featuredSource: List<MediaItemModel>,
    current: MediaItemModel?,
    isPlaying: Boolean,
    progress: Float,
    historyKeys: List<String>,
    playCounts: Map<String, Int>,
    battery: BatteryInfo,
    selectedKeys: Set<String>,
    showFeatured: Boolean,
    onPlay: (MediaItemModel, Boolean) -> Unit,
    onLongPress: (MediaItemModel) -> Unit,
    onOpenCurrent: () -> Unit,
    onTogglePlay: () -> Unit
) {
    val featured = current ?: featuredSource.firstOrNull()

    if (theme == SpiderLayoutTheme.CYBER_DECK) {
        item("hdr_telemetry") { TelemetryBar(visible.size, freeStorageText(), battery) }
    }
    if (theme == SpiderLayoutTheme.CLASSIC_VINYL) {
        item("hdr_deck") { MiniTurntableDeck(current, isPlaying, progress, onTogglePlay, onOpenCurrent) }
    }
    if (showFeatured && featured != null && theme != SpiderLayoutTheme.CLASSIC_VINYL) {
        item("hdr_featured") {
            FeaturedHero(featured, onPlay = { onPlay(featured, false) }, onMv = { onPlay(featured, true) })
        }
    }

    val videos = visible.filter { it.isVideo }
    if (theme == SpiderLayoutTheme.CINEMA_DARK) {
        val byKey = visible.associateBy { it.uniqueKey }
        val continueWatching = historyKeys.mapNotNull { byKey[it] }.filter { it.isVideo }.take(12)
        val mostPlayed = playCounts.entries.sortedByDescending { it.value }.mapNotNull { byKey[it.key] }.take(12)
        item("car_continue") { CarouselRow("متابعة المشاهدة", continueWatching, selectedKeys, true, { onPlay(it, false) }, onLongPress) }
        item("car_recent") { CarouselRow("أحدث الأفلام والفيديوهات", videos.take(14), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        item("car_most") { CarouselRow("الأكثر تشغيلاً 🔥", mostPlayed, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        item("car_music") { CarouselRow("موسيقى", visible.filter { !it.isVideo }.take(14), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
    } else if (theme != SpiderLayoutTheme.CLASSIC_VINYL) {
        item("car_recent_simple") {
            CarouselRow("أحدث الفيديوهات", videos.take(10), selectedKeys, false, { onPlay(it, false) }, onLongPress)
        }
    }
}
