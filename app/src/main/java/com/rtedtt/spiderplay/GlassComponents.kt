package com.rtedtt.spiderplay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

val GlassBaseDark = Color(0xFF0B0D13)
val SpiderCrimson = Color(0xFFE63946)
val SpiderCyan = Color(0xFF38BDF8)

data class DynamicArtworkPalette(val primaryGlow: Color, val secondaryGlow: Color)

fun paletteForItem(item: MediaItemModel?): DynamicArtworkPalette {
    if (item == null) return DynamicArtworkPalette(SpiderCrimson, SpiderCyan)
    val palettes = listOf(
        DynamicArtworkPalette(Color(0xFFE63946), Color(0xFFFF7B00)),
        DynamicArtworkPalette(Color(0xFF38BDF8), Color(0xFF818CF8)),
        DynamicArtworkPalette(Color(0xFF10B981), Color(0xFF06B6D4)),
        DynamicArtworkPalette(Color(0xFFF43F5E), Color(0xFFD946EF)),
        DynamicArtworkPalette(Color(0xFFF59E0B), Color(0xFFEF4444))
    )
    return palettes[abs(item.title.hashCode() + item.id.toInt()) % palettes.size]
}

@Composable
fun GlassAmbientBackground(
    accentPrimary: Color = SpiderCrimson,
    accentSecondary: Color = SpiderCyan,
    content: @Composable BoxScope.() -> Unit
) {
    val saver = LocalSpider.current.saver
    val spec = if (saver) snap<Color>() else tween<Color>(700)
    val animPrimary by animateColorAsState(accentPrimary, spec, label = "primaryGlow")
    val animSecondary by animateColorAsState(accentSecondary, spec, label = "secondaryGlow")
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF151822), Color(0xFF0E1118), Color(0xFF080A0E)))
        )
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val a = if (saver) 0.12f else 0.25f
            val b = if (saver) 0.08f else 0.18f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(animPrimary.copy(alpha = a), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.14f), radius = size.width * 0.72f
                ),
                radius = size.width * 0.72f, center = Offset(size.width * 0.85f, size.height * 0.14f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(animSecondary.copy(alpha = b), Color.Transparent),
                    center = Offset(size.width * 0.15f, size.height * 0.58f), radius = size.width * 0.75f
                ),
                radius = size.width * 0.75f, center = Offset(size.width * 0.15f, size.height * 0.58f)
            )
        }
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    fillAlpha: Float = 0.10f,
    solidBackdrop: Boolean = false,
    highlight: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val s = LocalSpider.current
    val haptic = rememberHaptic()
    val shape = themeShape(s.theme, cornerRadius)
    val baseAlpha = if (solidBackdrop) 0.94f else 0.76f
    val t = s.theme
    val topA = if (t.translucent) (fillAlpha + 0.68f).coerceAtMost(0.96f) else 0.96f
    val botA = if (t.translucent) baseAlpha else 0.96f
    val fill: Brush = Brush.verticalGradient(listOf(t.cardTop.copy(alpha = topA), t.cardBottom.copy(alpha = botA)))
    val borderBrush: Brush = if (t.accentBorder) {
        Brush.linearGradient(listOf(s.primary.copy(alpha = 0.85f), s.secondary.copy(alpha = 0.25f)))
    } else {
        Brush.linearGradient(listOf(t.borderA, t.borderB, t.borderA.copy(alpha = t.borderA.alpha * 0.6f)))
    }
    val softMod = if (t.shape == ShapeKind.SOFT) {
        Modifier.shadow(8.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
    } else Modifier
    val clickMod = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(
            onClick = { haptic(); onClick?.invoke() },
            onLongClick = if (onLongClick != null) ({ haptic(); onLongClick() }) else null
        )
    } else Modifier
    Box(
        modifier = modifier
            .then(softMod)
            .clip(shape)
            .background(fill)
            .border(if (highlight) 2.dp else 1.dp, if (highlight) SolidColor(s.primary) else borderBrush, shape)
            .then(clickMod),
        content = content
    )
}

@Composable
fun GlassCategoryPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val s = LocalSpider.current
    val haptic = rememberHaptic()
    val shape = themeShape(s.theme, 20.dp).let { if (s.theme.shape == ShapeKind.ROUND) CircleShape else it }
    val accentFill = s.theme.filledPill
    val bg = when {
        selected && accentFill -> s.primary
        selected -> Color.White.copy(alpha = 0.94f)
        else -> Color.White.copy(alpha = 0.09f)
    }
    val fg = when {
        selected && accentFill -> Color.White
        selected -> Color(0xFF111318)
        else -> Color.White.copy(alpha = 0.88f)
    }
    Box(
        Modifier.clip(shape).background(bg)
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.18f), shape)
            .clickable { haptic(); onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalSpider.current
    GlassCard(modifier = modifier.height(50.dp), cornerRadius = 25.dp, fillAlpha = 0.08f) {
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, "بحث", tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(20.dp))
            TextField(
                value = query, onValueChange = onQueryChange,
                placeholder = { Text("ابحث عن فيديو أو أغنية...", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp) },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = s.primary
                ),
                modifier = Modifier.weight(1f)
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, "مسح", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onVoice, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Mic, "بحث صوتي", tint = s.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ───────────────────────── المصوّر الصوتي الحي ─────────────────────────

@Composable
fun LiveVisualizer(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    bars: Int = 28,
    color: Color? = null
) {
    val s = LocalSpider.current
    val phase = rememberPhase(isPlaying, 1600)
    val c1 = color ?: s.primary
    val c2 = s.secondary
    Canvas(modifier) {
        val ph = phase.value
        val gap = 3.dp.toPx()
        val bw = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1f)
        for (i in 0 until bars) {
            val lvl = if (isPlaying) barLevel(i, ph) else 0.06f
            val x = i * (bw + gap)
            when (s.theme) {
                SpiderLayoutTheme.CYBER_DECK -> {
                    val blocks = 10
                    val bh = size.height / blocks
                    val lit = (lvl * blocks).toInt()
                    for (b in 0 until blocks) {
                        if (b < lit) drawRect(
                            if (b > blocks - 3) Color(0xFFFF4D4D) else if (b > blocks - 6) c2 else c1,
                            Offset(x, size.height - (b + 1) * bh + 1f), Size(bw, bh - 2f)
                        )
                    }
                }
                SpiderLayoutTheme.CLASSIC_VINYL -> {
                    val h = size.height * lvl
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color(0xFFFF5A3C), Color(0xFFFFB347), Color(0xFF7CFFB2)),
                            startY = size.height - h, endY = size.height
                        ),
                        Offset(x, size.height - h), Size(bw, h)
                    )
                }
                SpiderLayoutTheme.CINEMA_DARK -> {
                    val h = size.height * lvl
                    drawRect(Color.White.copy(alpha = 0.85f), Offset(x + bw * 0.35f, size.height - h), Size(bw * 0.3f, h))
                }
                else -> {
                    val h = size.height * lvl
                    drawRoundRect(
                        Brush.verticalGradient(listOf(c1, c2), startY = size.height - h, endY = size.height),
                        Offset(x, (size.height - h) / 2f), Size(bw, h), CornerRadius(bw / 2f)
                    )
                }
            }
        }
    }
}

// ───────────────────────── Splash ─────────────────────────

@Composable
fun GlassSplash(onFinished: () -> Unit) {
    val saver = LocalSpider.current.saver
    val scale = remember { Animatable(0.7f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val d = if (saver) 250 else 650
        alpha.animateTo(1f, tween(d))
        scale.animateTo(1f, tween(d, easing = FastOutSlowInEasing))
        kotlinx.coroutines.delay(if (saver) 150 else 450)
        alpha.animateTo(0f, tween(if (saver) 150 else 300))
        onFinished()
    }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF151822), Color(0xFF05060A)))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.scale(scale.value)) {
            Image(
                painterResource(R.drawable.ic_spiderplay_icon), "SpiderPlay",
                modifier = Modifier.size(120.dp).clip(CircleShape).background(Color.White.copy(alpha = alpha.value * 0.05f))
            )
            Spacer(Modifier.height(14.dp))
            Text("SpiderPlay", color = Color.White.copy(alpha = alpha.value), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Text("Final Edition v3.5", color = SpiderCyan.copy(alpha = alpha.value), fontSize = 12.sp)
        }
    }
}

// ───────────────────────── المعادل ومؤقت النوم والـ PIN ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerBottomSheet(
    bandLevels: List<Float>,
    onBandChange: (Int, Float) -> Unit,
    onPresetSelect: (String) -> Unit,
    loudnessGain: Float,
    onLoudnessChange: (Float) -> Unit,
    bassLevel: Float = 0f,
    onBassChange: (Float) -> Unit = {},
    virtLevel: Float = 0f,
    onVirtChange: (Float) -> Unit = {},
    customPresets: List<String> = emptyList(),
    onSavePreset: (String) -> Unit = {},
    onDeletePreset: (String) -> Unit = {},
    onResetOutput: () -> Unit = {},
    balance: Float = 0f,
    onBalanceChange: (Float) -> Unit = {},
    mono: Boolean = false,
    onMonoChange: (Boolean) -> Unit = {},
    preAmpDb: Float = 0f,
    onPreAmpChange: (Float) -> Unit = {},
    nightMode: Boolean = false,
    onNightModeChange: (Boolean) -> Unit = {},
    onTestTone: () -> Unit = {},
    boostDb: Float = 0f,
    routeLabel: String = "",
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var customs by remember(customPresets) { mutableStateOf(customPresets) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF151822), contentColor = Color.White) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("معادل الصوت ومضخم البيز", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Rounded.GraphicEq, null, tint = LocalSpider.current.primary)
            }
            Text("المؤثرات تعمل فقط عند تحريك الأشرطة — وهي مطفأة افتراضياً لضمان صوت نقي على البلوتوث.", fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
            Row(Modifier.fillMaxWidth().horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("عادي", "بيز قوي", "بوب", "هيب هوب", "صافي", "نقاء الصوت / حوار").forEach { p ->
                    GlassCategoryPill(p, false) { onPresetSelect(p) }
                }
                customs.forEach { p ->
                    GlassCategoryPill("⭐ $p", false) { onPresetSelect(p) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it.take(18).replace("|", "").replace(",", "") },
                    label = { Text("اسم إعداد جديد") }, singleLine = true, modifier = Modifier.weight(1f)
                )
                GlassCategoryPill("حفظ", true) {
                    if (newName.isNotBlank()) { onSavePreset(newName.trim()); customs = (customs + newName.trim()).distinct(); newName = "" }
                }
            }
            if (customs.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    customs.forEach { p -> GlassCategoryPill("🗑 حذف $p", false) { onDeletePreset(p); customs = customs - p } }
                }
            }
            if (routeLabel.isNotEmpty()) {
                Text("🎧 الإعدادات تُحفظ تلقائياً لهذا المخرج: $routeLabel", fontSize = 11.sp, color = SpiderCyan)
            }
            // مؤشر الهامش (Headroom): أخضر آمن • كهرماني تحذير • أحمر خطر تشويه
            val hr = when { boostDb < 4f -> Color(0xFF22C55E); boostDb < 9f -> Color(0xFFF59E0B); else -> Color(0xFFEF4444) }
            val hrText = when { boostDb < 4f -> "هامش آمن"; boostDb < 9f -> "هامش متوسط"; else -> "خطر تشويه — خفّض الرفع" }
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("مؤشر الهامش (تقدير)", fontSize = 13.sp, color = hr)
                    Text(hrText, fontSize = 12.sp, color = hr, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f))) {
                    Box(Modifier.fillMaxWidth((boostDb / 14f).coerceIn(0.04f, 1f)).fillMaxHeight().background(hr))
                }
            }
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("توازن الشمال / اليمين", fontSize = 13.sp, color = SpiderCyan)
                    Text(if (kotlin.math.abs(balance) < 0.02f) "المنتصف" else if (balance < 0) "شمال ${(-balance * 100).toInt()}%" else "يمين ${(balance * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(value = balance, onValueChange = onBalanceChange, valueRange = -1f..1f, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = SpiderCyan))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassCategoryPill("توسيط", false) { onBalanceChange(0f) }
                    GlassCategoryPill("🔊 اختبار يمين / شمال", false, onTestTone)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("صوت أحادي (Mono)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("دمج القناتين — مفيد لسماعة واحدة", fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
                }
                Switch(checked = mono, onCheckedChange = onMonoChange)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("الوضع الليلي (موازنة الصوت)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("يلطّف الأصوات العالية المفاجئة. مطفأ = صوت نقي للبلوتوث", fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
                }
                Switch(checked = nightMode, onCheckedChange = onNightModeChange)
            }
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("Pre-Amp (قبل المعادل)", fontSize = 13.sp, color = SpiderCyan)
                    Text(String.format(java.util.Locale.US, "%+.1f dB", preAmpDb), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(value = preAmpDb, onValueChange = { onPreAmpChange((kotlin.math.round(it * 2f) / 2f)) }, valueRange = -6f..6f, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = SpiderCyan))
            }
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("مضخم الصوت الفائق (Volume Boost)", fontSize = 13.sp, color = SpiderCyan)
                    Text("${100 + (loudnessGain * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = loudnessGain, onValueChange = onLoudnessChange,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = SpiderCyan)
                )
            }
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("تعزيز البيز (Bass Boost)", fontSize = 13.sp, color = SpiderCyan)
                    Text("${(bassLevel * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(value = bassLevel, onValueChange = onBassChange, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = SpiderCyan))
            }
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("مجسّم 3D (Virtualizer)", fontSize = 13.sp, color = SpiderCyan)
                    Text("${(virtLevel * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(value = virtLevel, onValueChange = onVirtChange, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = SpiderCyan))
            }
            val freq = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
            bandLevels.forEachIndexed { idx, level ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(freq.getOrElse(idx) { "B${idx + 1}" }, fontSize = 12.sp, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.width(48.dp))
                    Slider(
                        value = level, onValueChange = { onBandChange(idx, it) }, modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = LocalSpider.current.primary)
                    )
                }
            }
            Button(
                onClick = onResetOutput, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2F42))
            ) { Text("🔄 إعادة ضبط مخرج الصوت (صوت نقي)", color = Color.White) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** يسمح بالتمرير الأفقي لصف الأزرار بدون استيراد إضافي في كل مكان. */
@Composable
fun Modifier.horizontalScrollSafe(): Modifier =
    this.then(Modifier.horizontalScroll(rememberScrollState()))

@Composable
fun SleepTimerDialog(remainingMinutes: Int?, onSelectMinutes: (Int?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28),
        titleContentColor = Color.White, textContentColor = Color.White,
        title = {
            Text(if (remainingMinutes != null) "مؤقت النوم (متبقي $remainingMinutes د)" else "مؤقت النوم الذكي", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 45, 60).forEach { mins ->
                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 14.dp, onClick = { onSelectMinutes(mins); onDismiss() }) {
                        Text("إيقاف تلقائي بعد $mins دقيقة", color = Color.White, modifier = Modifier.padding(14.dp))
                    }
                }
                if (remainingMinutes != null) {
                    TextButton(onClick = { onSelectMinutes(null); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Text("إلغاء المؤقت الحالي", color = LocalSpider.current.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = SpiderCyan) } }
    )
}

@Composable
fun PinVaultDialog(existingPin: String?, onPinSuccess: (String) -> Unit, onDismiss: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val primary = LocalSpider.current.primary
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28),
        titleContentColor = Color.White, textContentColor = Color.White,
        title = {
            Text(
                if (existingPin == null) "إنشاء رقم سري للخزنة (4 أرقام)" else "أدخل الرقم السري للخزنة 🔒",
                fontWeight = FontWeight.Bold, fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) input = it },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    placeholder = { Text("****", color = Color.White.copy(alpha = 0.4f)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = primary
                    )
                )
                if (errorMsg != null) Text(errorMsg ?: "", color = primary, fontSize = 12.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        input.length != 4 -> errorMsg = "أدخل 4 أرقام بالضبط"
                        existingPin == null || input == existingPin -> onPinSuccess(input)
                        else -> errorMsg = "الرقم السري غير صحيح!"
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = primary)
            ) { Text(if (existingPin == null) "حفظ وفتح" else "دخول", color = Color.White) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء", color = Color.White.copy(alpha = 0.7f)) } }
    )
}

// ───────────────────────── حوارات عامة ─────────────────────────

@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    label: String,
    confirmLabel: String = "حفظ",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    val primary = LocalSpider.current.primary
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28),
        titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                label = { Text(label, color = Color.White.copy(alpha = 0.6f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = primary
                )
            )
        },
        confirmButton = {
            Button(
                onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = primary)
            ) { Text(confirmLabel, color = Color.White) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء", color = Color.White.copy(alpha = 0.7f)) } }
    )
}

data class MenuAction(val label: String, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String, actions: List<MenuAction>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF151822), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )
            actions.forEach { a ->
                Row(
                    Modifier.fillMaxWidth().clickable { onDismiss(); a.onClick() }.padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(a.icon, null, tint = if (a.danger) Color(0xFFFF6B6B) else LocalSpider.current.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(a.label, color = if (a.danger) Color(0xFFFF6B6B) else Color.White, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
fun PlaylistPickerDialog(
    playlists: Collection<String>,
    onPick: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        TextInputDialog("قائمة تشغيل جديدة", "", "اسم القائمة", "إنشاء", onConfirm = { onCreate(it) }, onDismiss = { creating = false })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28),
        titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text("إضافة إلى قائمة تشغيل", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (playlists.isEmpty()) Text("لا توجد قوائم بعد — أنشئ أول قائمة.", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                playlists.forEach { name ->
                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 14.dp, onClick = { onPick(name) }) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.QueueMusic, null, tint = SpiderCyan)
                            Spacer(Modifier.width(10.dp))
                            Text(name, color = Color.White)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { creating = true }) { Text("＋ قائمة جديدة", color = LocalSpider.current.primary, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = Color.White.copy(alpha = 0.7f)) } }
    )
}

// ───────────────────────── الإعدادات والأدوات ─────────────────────────

data class SettingsUi(
    val theme: SpiderLayoutTheme,
    val accent: AccentOption,
    val saverManual: Boolean,
    val saverActive: Boolean,
    val haptics: Boolean,
    val shake: Boolean,
    val skipSilence: Boolean,
    val crossfadeSec: Int,
    val listenMs: Long,
    val totalPlays: Int,
    val hiddenFolders: List<String>,
    val allFilesGranted: Boolean,
    val batteryLevel: Int,
    val controlsHideSec: Int = 4,
    val topItems: List<String> = emptyList(),
    val accentAll: Boolean = false,
    val amoled: Boolean = false,
    val replayGain: Boolean = true,
    val doubleTapSec: Int = 10,
    val streamQuality: Int = 1,
    val cacheMb: Long = 0L,
    val lockedFolders: List<String> = emptyList(),
    val barButtons: List<String> = listOf("rotate", "lock", "speed", "audio"),
    val wifiOnly: Boolean = false,
    val autoOpen: Boolean = true
)

class SettingsCallbacks(
    val onTheme: (SpiderLayoutTheme) -> Unit,
    val onAccent: (AccentOption) -> Unit,
    val onSaver: (Boolean) -> Unit,
    val onHaptics: (Boolean) -> Unit,
    val onShake: (Boolean) -> Unit,
    val onSkipSilence: (Boolean) -> Unit,
    val onCrossfade: (Int) -> Unit,
    val onUnhideFolder: (String) -> Unit,
    val onBackup: () -> Unit,
    val onRestore: () -> Unit,
    val onDeepScan: () -> Unit,
    val onCleaner: () -> Unit,
    val onGrantAllFiles: () -> Unit,
    val onDriveMode: () -> Unit,
    val onControlsHide: (Int) -> Unit = {},
    val onAccentAll: (Boolean) -> Unit = {},
    val onAmoled: (Boolean) -> Unit = {},
    val onReplayGain: (Boolean) -> Unit = {},
    val onDoubleTapSec: (Int) -> Unit = {},
    val onStreamQuality: (Int) -> Unit = {},
    val onClearCache: () -> Unit = {},
    val onUnlockFolder: (String) -> Unit = {},
    val onBarButtons: (List<String>) -> Unit = {},
    val onWifiOnly: (Boolean) -> Unit = {},
    val onAutoOpen: (Boolean) -> Unit = {}
)

@Composable
private fun SwitchRow(label: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val primary = LocalSpider.current.primary
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Color.White, fontSize = 14.sp)
            if (sub != null) Text(sub, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = primary)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(ui: SettingsUi, cb: SettingsCallbacks, onDismiss: () -> Unit) {
    val primary = ui.accent.primary
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF121520), contentColor = Color.White) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("أدوات وإعدادات SpiderPlay ⚙️", fontSize = 18.sp, fontWeight = FontWeight.Bold)

            // أدوات سريعة
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolButton("🚗 وضع القيادة", Modifier.weight(1f)) { onDismiss(); cb.onDriveMode() }
                ToolButton("🧹 منظف التخزين", Modifier.weight(1f)) { onDismiss(); cb.onCleaner() }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolButton("🔎 مسح عميق", Modifier.weight(1f)) { onDismiss(); cb.onDeepScan() }
                ToolButton("💾 نسخ احتياطي", Modifier.weight(1f)) { cb.onBackup() }
                ToolButton("♻️ استعادة", Modifier.weight(1f)) { cb.onRestore() }
            }

            // الثيمات
            Text("تصميم التطبيق", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            SpiderLayoutTheme.entries.forEach { t ->
                val sel = t == ui.theme
                val tp = t.fixedPrimary ?: primary
                val ts = t.fixedSecondary ?: ui.accent.secondary
                Row(
                    Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        .background(if (sel) tp.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f))
                        .border(if (sel) 2.dp else 1.dp, if (sel) tp else Color.White.copy(alpha = 0.1f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        .clickable { cb.onTheme(t) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // بطاقة معاينة حية مصغّرة للثيم
                    Box(
                        Modifier.size(width = 64.dp, height = 46.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .background(Brush.verticalGradient(listOf(t.bgTop, t.bgMid, t.bgBottom)))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                    ) {
                        Box(
                            Modifier.align(Alignment.Center).offset(y = (-4).dp).size(width = 44.dp, height = 18.dp)
                                .clip(themeShape(t, 6.dp)).background(Brush.verticalGradient(listOf(t.cardTop, t.cardBottom)))
                                .border(1.dp, t.borderA, themeShape(t, 6.dp))
                        )
                        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(tp))
                            Box(Modifier.size(7.dp).clip(CircleShape).background(ts))
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.7f)))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${t.emoji} ${t.title}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(t.tagline, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                    }
                    if (sel) Icon(Icons.Rounded.CheckCircle, null, tint = tp)
                }
            }

            // استوديو الألوان
            Text("استوديو لون التمييز (Glass Accent)", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("تطبيق لون التمييز على كل الثيمات", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("يصبغ الأزرار وشريط التقديم والتوهج حتى في الثيمات ذات الألوان الثابتة", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                }
                Switch(checked = ui.accentAll, onCheckedChange = cb.onAccentAll)
            }
            Row(Modifier.fillMaxWidth().horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccentOption.entries.forEach { a ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { cb.onAccent(a) }) {
                        Box(
                            Modifier.size(42.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(a.primary, a.secondary)))
                                .border(if (a == ui.accent) 3.dp else 1.dp, if (a == ui.accent) Color.White else Color.White.copy(alpha = 0.3f), CircleShape)
                        )
                        Text(a.label, fontSize = 9.sp, color = Color.White.copy(alpha = 0.75f))
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("وضع AMOLED الأسود النقي", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("خلفيات #000000 وإيقاف التوهج والأنيميشن لتوفير البطارية", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                }
                Switch(checked = ui.amoled, onCheckedChange = cb.onAmoled)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("مُسوّي مستوى الصوت (ReplayGain)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("يقرأ وسم REPLAYGAIN ويخفّض المقاطع الأعلى صوتاً", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                }
                Switch(checked = ui.replayGain, onCheckedChange = cb.onReplayGain)
            }
            Text("مدة القفز بالنقر المزدوج", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Row(Modifier.fillMaxWidth().horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30).forEach { v -> GlassCategoryPill("${v}s", ui.doubleTapSec == v) { cb.onDoubleTapSec(v) } }
            }
            // ── البث والتحميل الأونلاين ──
            Text("☁️ البث والتحميل الأونلاين", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("جودة البث والتحميل (صوت فقط لتوفير الباقة)", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            Row(Modifier.fillMaxWidth().horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StreamQuality.entries.forEachIndexed { i, q -> GlassCategoryPill(q.label, ui.streamQuality == i) { cb.onStreamQuality(i) } }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("الكاش المؤقت: ${ui.cacheMb} MB / 150 MB", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                GlassCategoryPill("مسح الكاش", false) { cb.onClearCache() }
            }
            // ── المجلدات المقفلة ──
            Text("🔒 المجلدات المقفلة بالـ PIN", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            if (ui.lockedFolders.isEmpty()) {
                Text("لا توجد مجلدات مقفلة. اضغط مطوّلاً على أي مجلد ثم «قفل المجلد».", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            } else {
                ui.lockedFolders.forEach { dir ->
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(dir.substringAfterLast('/').ifBlank { dir }, color = Color.White, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        GlassCategoryPill("فتح القفل 🔓", false) { cb.onUnlockFolder(dir) }
                    }
                }
            }
            // ── أزرار شريط الفيديو ──
            Text("🎬 أزرار شريط الفيديو السفلي (اختر 4)", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("الباقي يظهر في قائمة ⋮", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            Row(Modifier.fillMaxWidth().horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("rotate" to "تدوير", "lock" to "قفل", "speed" to "سرعة", "audio" to "كموسيقى", "mv" to "MV", "night" to "ليلي", "mirror" to "قلب", "aspect" to "أبعاد", "pip" to "نافذة", "shot" to "لقطة").forEach { (id, label) ->
                    val on = ui.barButtons.contains(id)
                    GlassCategoryPill(label, on) {
                        val next = if (on) ui.barButtons - id else if (ui.barButtons.size < 4) ui.barButtons + id else ui.barButtons
                        if (next.isNotEmpty()) cb.onBarButtons(next)
                    }
                }
            }

            Text("إخفاء أشرطة الفيديو تلقائياً", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Row(Modifier.fillMaxWidth().horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "لا تختفي", 3 to "3 ث", 4 to "4 ث", 6 to "6 ث", 10 to "10 ث").forEach { (v, l) ->
                    GlassCategoryPill(l, ui.controlsHideSec == v) { cb.onControlsHide(v) }
                }
            }

            SwitchRow(
                "وضع توفير البطارية",
                if (ui.saverActive && !ui.saverManual) "مفعّل تلقائياً (البطارية ${ui.batteryLevel}%)" else "يقلل الشفافية والحركات والأنيميشن",
                ui.saverManual, cb.onSaver
            )
            SwitchRow("اهتزاز اللمس (Haptic)", "اهتزاز خفيف عند الأزرار والإيماءات", ui.haptics, cb.onHaptics)
            SwitchRow("الهز للتخطي (Shake to Skip)", "هز الموبايل ينقل للمقطع التالي", ui.shake, cb.onShake)
            SwitchRow("تخطي الصمت (Skip Silence)", "يتخطى الفراغات الصامتة في الصوت", ui.skipSilence, cb.onSkipSilence)

            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("المزج بين الأغاني (Crossfade)", color = Color.White, fontSize = 14.sp)
                    Text(if (ui.crossfadeSec == 0) "متوقف" else "${ui.crossfadeSec} ث", color = primary, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = ui.crossfadeSec.toFloat(), onValueChange = { cb.onCrossfade(it.toInt()) },
                    valueRange = 0f..10f, steps = 9,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = primary)
                )
            }

            if (!ui.allFilesGranted) {
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = 16.dp, onClick = cb.onGrantAllFiles) {
                    Column(Modifier.padding(14.dp)) {
                        Text("السماح بالوصول لكل الملفات", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            "مطلوب لاكتشاف ملفات الكلمات .lrc والترجمة .srt/.vtt المجاورة تلقائياً والمسح العميق.",
                            color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp
                        )
                    }
                }
            }

            // الإحصائيات
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("📊 إحصائيات الاستماع", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("إجمالي وقت التشغيل: ${formatListenTime(ui.listenMs)}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    Text("عدد مرات التشغيل: ${ui.totalPlays}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    if (ui.topItems.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("🏆 الأكثر تشغيلاً", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        ui.topItems.forEachIndexed { i, line ->
                            Text("${i + 1}. $line", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }

            // المجلدات المخفية
            if (ui.hiddenFolders.isNotEmpty()) {
                Text("المجلدات المخفية", color = ui.accent.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                ui.hiddenFolders.forEach { f ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FolderOff, null, tint = Color.White.copy(alpha = 0.6f))
                        Spacer(Modifier.width(8.dp))
                        Text(f.substringAfterLast('/').ifEmpty { f }, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                        TextButton(onClick = { cb.onUnhideFolder(f) }) { Text("إظهار", color = SpiderCyan) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier.height(52.dp), cornerRadius = 14.dp, onClick = onClick) {
        Box(Modifier.fillMaxSize().padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
