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

enum class ShapeKind { ROUND, CUT, TIGHT, CINEMA, FRAME, SOFT }
enum class NavKind { CAPSULE, HUD, RACK, FLAT, NOIR_DOCK, CENTER_ACTION, GOLD_BAR, EMERALD_TABS, WAVE_PILL, NEUMORPH, UNDERLINE }
enum class PlayerKind { COVER, VINYL, STACK, LAYERED, FRAMED, RING, HUD, WIDE, CIRCLE, SQUARE, BLUR }
enum class SeekKind { LINE, LASER, WAVEFORM, TICKS, SINE, GOLD, NEUMORPH }
enum class HomeKind { HERO_ROW, HUD, DECK, POSTERS, EDITORIAL, STACK_HERO, FRAMED, STATS, RING, RECENTS }

/**
 * كل ثيم = "مواصفات" كاملة: خلفية + بطاقات + حدود + شكل + شريط تنقل + مشغل صوت + شريط تقديم + تخطيط الرئيسية.
 * الأسماء (name) ثابتة => الثيمات القديمة تبقى محفوظة عند التحديث من v3.5.
 */
enum class SpiderLayoutTheme(
    val title: String,
    val tagline: String,
    val emoji: String,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val cardTop: Color,
    val cardBottom: Color,
    val borderA: Color,
    val borderB: Color,
    val accentBorder: Boolean = false,
    val translucent: Boolean = false,
    val fixedPrimary: Color? = null,
    val fixedSecondary: Color? = null,
    val shape: ShapeKind = ShapeKind.ROUND,
    val nav: NavKind = NavKind.CAPSULE,
    val player: PlayerKind = PlayerKind.COVER,
    val seek: SeekKind = SeekKind.LINE,
    val home: HomeKind = HomeKind.HERO_ROW,
    val filledPill: Boolean = false,
    val miniHeight: Int = 58,
    val serif: Boolean = false
) {
    VISION_GLASS(
        "زجاجي visionOS", "كبسولات شفافة عائمة + هالة الغلاف الديناميكية", "🪟",
        bgTop = Color(0xFF151822), bgMid = Color(0xFF0E1118), bgBottom = Color(0xFF080A0E),
        cardTop = Color(0xFF232838), cardBottom = Color(0xFF141720),
        borderA = Color(0x5CFFFFFF), borderB = Color(0x14FFFFFF),
        translucent = true, nav = NavKind.CAPSULE, player = PlayerKind.COVER, seek = SeekKind.LINE,
        home = HomeKind.HERO_ROW, miniHeight = 56
    ),
    CYBER_DECK(
        "سطح سايبربانك HUD", "خط ليزر نيون نحيف + شريط قياسات HUD زاوي", "🤖",
        bgTop = Color(0xFF04060C), bgMid = Color(0xFF04060C), bgBottom = Color(0xFF04060C),
        cardTop = Color(0xFF0A101C), cardBottom = Color(0xFF0A101C),
        borderA = Color(0x33FFFFFF), borderB = Color(0x14FFFFFF),
        accentBorder = true, shape = ShapeKind.CUT, nav = NavKind.HUD, player = PlayerKind.HUD,
        seek = SeekKind.LASER, home = HomeKind.HUD, filledPill = true, miniHeight = 46
    ),
    CLASSIC_VINYL(
        "استوديو كلاسيك", "رَف أنالوج دافئ + مشغل أسطوانات مع ذراع متحركة", "📻",
        bgTop = Color(0xFF2E1E12), bgMid = Color(0xFF1B1109), bgBottom = Color(0xFF0F0905),
        cardTop = Color(0xFF3A2616), cardBottom = Color(0xFF22150B),
        borderA = Color(0xFFD4B06A), borderB = Color(0xFF6B4A22),
        shape = ShapeKind.TIGHT, nav = NavKind.RACK, player = PlayerKind.VINYL, seek = SeekKind.LINE,
        home = HomeKind.DECK, filledPill = true, miniHeight = 56
    ),
    CINEMA_DARK(
        "سينما OLED", "أسود كامل + ملصقات عريضة + واجهة تختفي تلقائياً", "🎬",
        bgTop = Color(0xFF000000), bgMid = Color(0xFF000000), bgBottom = Color(0xFF000000),
        cardTop = Color(0xFF0B0B0B), cardBottom = Color(0xFF0B0B0B),
        borderA = Color(0x1FFFFFFF), borderB = Color(0x1FFFFFFF),
        shape = ShapeKind.CINEMA, nav = NavKind.FLAT, player = PlayerKind.WIDE, seek = SeekKind.LINE,
        home = HomeKind.POSTERS, miniHeight = 52
    ),
    NOIR_VINYL(
        "نوار فينيل الفاخر", "أسود فاحم + قرمزي متوهج + أسطوانة كاملة وذراع بإبرة حمراء", "🖤",
        bgTop = Color(0xFF08080A), bgMid = Color(0xFF0B0608), bgBottom = Color(0xFF000000),
        cardTop = Color(0xFF150A0D), cardBottom = Color(0xFF0C0709),
        borderA = Color(0x73E63946), borderB = Color(0x1AE63946),
        fixedPrimary = Color(0xFFE63946), fixedSecondary = Color(0xFFFF6B6B),
        nav = NavKind.NOIR_DOCK, player = PlayerKind.VINYL, seek = SeekKind.WAVEFORM,
        home = HomeKind.EDITORIAL, filledPill = true, miniHeight = 56, serif = true
    ),
    CRIMSON_AURA(
        "وهج الغروب الزجاجي", "قرمزي ← عنبري + زجاج متجمد + أزرار متوهجة", "🌇",
        bgTop = Color(0xFF1F0505), bgMid = Color(0xFF4A0D0A), bgBottom = Color(0xFF9A3412),
        cardTop = Color(0xFF4A1210), cardBottom = Color(0xFF2A0907),
        borderA = Color(0x59FFB38A), borderB = Color(0x14FFB38A),
        translucent = true, fixedPrimary = Color(0xFFFF4B3E), fixedSecondary = Color(0xFFFF9F43),
        nav = NavKind.CENTER_ACTION, player = PlayerKind.STACK, seek = SeekKind.TICKS,
        home = HomeKind.STACK_HERO, filledPill = true, miniHeight = 56
    ),
    MIDNIGHT_GOLD(
        "منتصف الليل الملكي", "كحلي ملكي + أطر هندسية ذهبية + زوايا مذهّبة", "👑",
        bgTop = Color(0xFF091020), bgMid = Color(0xFF0B1530), bgBottom = Color(0xFF060B18),
        cardTop = Color(0xFF101A33), cardBottom = Color(0xFF0A1226),
        borderA = Color(0xD9D4AF37), borderB = Color(0x59D4AF37),
        fixedPrimary = Color(0xFFD4AF37), fixedSecondary = Color(0xFFF5B301),
        shape = ShapeKind.FRAME, nav = NavKind.GOLD_BAR, player = PlayerKind.FRAMED, seek = SeekKind.GOLD,
        home = HomeKind.FRAMED, filledPill = true, miniHeight = 54, serif = true
    ),
    EMERALD_VELVET(
        "الزمرد الداكن", "بطاقات زمردية متراكبة + إضاءة نعناعية + أقسام منظمة", "💎",
        bgTop = Color(0xFF041A14), bgMid = Color(0xFF052E22), bgBottom = Color(0xFF021210),
        cardTop = Color(0xFF064E3B), cardBottom = Color(0xFF053B2D),
        borderA = Color(0x8010B981), borderB = Color(0x1F10B981),
        fixedPrimary = Color(0xFF10B981), fixedSecondary = Color(0xFF6EE7B7),
        nav = NavKind.EMERALD_TABS, player = PlayerKind.LAYERED, seek = SeekKind.LINE,
        home = HomeKind.STATS, filledPill = true, miniHeight = 56
    ),
    OCEAN_ABYSS(
        "أعماق المحيط", "تدرّج تركوازي عميق + بطاقات ساحلية + شريط موجي", "🌊",
        bgTop = Color(0xFF041B29), bgMid = Color(0xFF07344A), bgBottom = Color(0xFF0E7490),
        cardTop = Color(0xFF0F4C63), cardBottom = Color(0xFF0A3347),
        borderA = Color(0x6667E8F9), borderB = Color(0x1A67E8F9),
        translucent = true, fixedPrimary = Color(0xFF22D3EE), fixedSecondary = Color(0xFF2DD4BF),
        nav = NavKind.WAVE_PILL, player = PlayerKind.COVER, seek = SeekKind.SINE,
        home = HomeKind.HERO_ROW, filledPill = true, miniHeight = 56
    ),
    NEUMORPH_MINIMAL(
        "نيومورفيزم انسيابي", "أسطح ناعمة بارزة + حلقة تقدّم حول الغلاف + أزرار هادئة", "🌙",
        bgTop = Color(0xFF212838), bgMid = Color(0xFF1B212E), bgBottom = Color(0xFF161B26),
        cardTop = Color(0xFF283044), cardBottom = Color(0xFF1D2333),
        borderA = Color(0x1AFFFFFF), borderB = Color(0x05FFFFFF),
        fixedPrimary = Color(0xFF9FB4FF), fixedSecondary = Color(0xFFE2E8F0),
        shape = ShapeKind.SOFT, nav = NavKind.NEUMORPH, player = PlayerKind.RING, seek = SeekKind.NEUMORPH,
        home = HomeKind.RING, miniHeight = 56
    ),
    LAVENDER_GLASS(
        "لافندر زجاجي", "زجاج بنفسجي-أزرق حالم + أزرار وردية (مستوحى من التصميم الأول)", "🔮",
        bgTop = Color(0xFF2B2A6B), bgMid = Color(0xFF3A2F86), bgBottom = Color(0xFF1B1A4A),
        cardTop = Color(0xFF5A57C9), cardBottom = Color(0xFF3B3896),
        borderA = Color(0x66FFFFFF), borderB = Color(0x1FFFFFFF),
        translucent = true, fixedPrimary = Color(0xFFB79BFF), fixedSecondary = Color(0xFFF0ABFC),
        nav = NavKind.CAPSULE, player = PlayerKind.BLUR, seek = SeekKind.LINE,
        home = HomeKind.HERO_ROW, miniHeight = 56
    ),
    AMBER_STUDIO(
        "استوديو العنبر", "فحمي داكن + برتقالي دافئ + تبويب سفلي نظيف (مستوحى من Mume)", "🟠",
        bgTop = Color(0xFF181A21), bgMid = Color(0xFF14161C), bgBottom = Color(0xFF0E0F13),
        cardTop = Color(0xFF22252E), cardBottom = Color(0xFF1B1E26),
        borderA = Color(0x14FFFFFF), borderB = Color(0x0AFFFFFF),
        fixedPrimary = Color(0xFFFF8A1F), fixedSecondary = Color(0xFFFFB74D),
        shape = ShapeKind.CINEMA, nav = NavKind.UNDERLINE, player = PlayerKind.SQUARE, seek = SeekKind.LINE,
        home = HomeKind.RECENTS, filledPill = true, miniHeight = 54
    ),
    NEON_MAGENTA(
        "نيون ماجنتا", "بنفسجي ليلي + ماجنتا متوهج + ليزر (مستوحى من Rling)", "💗",
        bgTop = Color(0xFF110B24), bgMid = Color(0xFF1B0F36), bgBottom = Color(0xFF07050F),
        cardTop = Color(0xFF241446), cardBottom = Color(0xFF150C2B),
        borderA = Color(0x99FF2D95), borderB = Color(0x1FFF2D95),
        fixedPrimary = Color(0xFFFF2D95), fixedSecondary = Color(0xFF7C4DFF),
        nav = NavKind.UNDERLINE, player = PlayerKind.CIRCLE, seek = SeekKind.LASER,
        home = HomeKind.HERO_ROW, filledPill = true, miniHeight = 52
    )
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
    val haptics: Boolean = true,
    val accentOverride: Boolean = false,  // true = لون التمييز يصبغ كل الثيمات الـ 13
    val amoled: Boolean = false           // أسود نقي #000000 بلا توهج
) {
    val primary: Color get() = if (accentOverride) accent.primary else (theme.fixedPrimary ?: accent.primary)
    val secondary: Color get() = if (accentOverride) accent.secondary else (theme.fixedSecondary ?: accent.secondary)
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

fun themeShape(theme: SpiderLayoutTheme, radius: Dp): Shape = when (theme.shape) {
    ShapeKind.ROUND -> RoundedCornerShape(radius)
    ShapeKind.CUT -> CutCornerShape(topStart = radius * 0.6f, topEnd = 0.dp, bottomEnd = radius * 0.6f, bottomStart = 0.dp)
    ShapeKind.TIGHT -> RoundedCornerShape(minOf(radius, 8.dp))
    ShapeKind.CINEMA -> RoundedCornerShape(minOf(radius, 12.dp))
    ShapeKind.FRAME -> CutCornerShape(minOf(radius, 12.dp))
    ShapeKind.SOFT -> RoundedCornerShape(radius + 4.dp)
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
            fontFamily = when {
                s.theme == SpiderLayoutTheme.CYBER_DECK -> FontFamily.Monospace
                s.theme.serif -> FontFamily.Serif
                else -> FontFamily.Default
            }
        )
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
