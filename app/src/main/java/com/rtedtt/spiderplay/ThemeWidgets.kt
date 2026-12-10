package com.rtedtt.spiderplay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ───────────────────────── شريط التقديم (لكل ثيم شكل) ─────────────────────────

/**
 * شريط تقديم مخصص يرسم نفسه حسب الثيم:
 * LINE خط نحيف • LASER ليزر نيون • WAVEFORM موجة صوتية • TICKS شرطات عمودية
 * SINE موجة جيبية • GOLD خط ذهبي بمعين • NEUMORPH مسار غائر بمقبض ناعم.
 * [onSeek] يُستدعى أثناء السحب والنقر، و[onSeekFinished] عند رفع الإصبع.
 */
@Composable
fun ThemedSeekBar(
    fraction: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    kind: SeekKind = LocalSpider.current.theme.seek,
    onSeekFinished: () -> Unit = {},
    seed: Int = 0
) {
    val s = LocalSpider.current
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val seekCb by rememberUpdatedState(onSeek)
    val doneCb by rememberUpdatedState(onSeekFinished)
    val primary = s.primary
    val secondary = s.secondary
    val h = when (kind) {
        SeekKind.WAVEFORM -> 44.dp
        SeekKind.TICKS -> 40.dp
        SeekKind.SINE -> 36.dp
        SeekKind.NEUMORPH -> 34.dp
        else -> 28.dp
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(h)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    seekCb((o.x / size.width).coerceIn(0f, 1f))
                    doneCb()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        dragging = true
                        dragFrac = (o.x / size.width).coerceIn(0f, 1f)
                        seekCb(dragFrac)
                    },
                    onDragEnd = { dragging = false; doneCb() },
                    onDragCancel = { dragging = false; doneCb() }
                ) { change, _ ->
                    change.consume()
                    dragFrac = (change.position.x / size.width).coerceIn(0f, 1f)
                    seekCb(dragFrac)
                }
            }
    ) {
        val p = (if (dragging) dragFrac else fraction).coerceIn(0f, 1f)
        val w = size.width
        val hh = size.height
        val cy = hh / 2f
        val px = w * p
        val dim = Color.White.copy(alpha = 0.22f)
        when (kind) {
            SeekKind.LINE -> {
                val tw = 3.dp.toPx()
                drawLine(dim, Offset(0f, cy), Offset(w, cy), tw, StrokeCap.Round)
                drawLine(primary, Offset(0f, cy), Offset(px, cy), tw, StrokeCap.Round)
                drawCircle(Color.White, if (dragging) 8.dp.toPx() else 6.dp.toPx(), Offset(px, cy))
            }
            SeekKind.LASER -> {
                drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, cy), Offset(w, cy), 1.5.dp.toPx())
                for (i in 0..10) {
                    val x = w * i / 10f
                    drawLine(Color.White.copy(alpha = 0.18f), Offset(x, cy - 4.dp.toPx()), Offset(x, cy + 4.dp.toPx()), 1f)
                }
                drawLine(primary.copy(alpha = 0.25f), Offset(0f, cy), Offset(px, cy), 7.dp.toPx(), StrokeCap.Round)
                drawLine(
                    Brush.horizontalGradient(listOf(secondary, primary), startX = 0f, endX = px.coerceAtLeast(1f)),
                    Offset(0f, cy), Offset(px, cy), 2.dp.toPx()
                )
                drawRect(Color.White, Offset(px - 1.5.dp.toPx(), cy - 7.dp.toPx()), Size(3.dp.toPx(), 14.dp.toPx()))
            }
            SeekKind.WAVEFORM -> {
                val n = 56
                val gap = 2.dp.toPx()
                val bw = ((w - gap * (n - 1)) / n).coerceAtLeast(1f)
                for (i in 0 until n) {
                    val a = abs(sin(i * 0.71 + seed)).toFloat()
                    val b = abs(cos(i * 0.29 + seed * 0.5)).toFloat()
                    val bh = hh * (0.18f + 0.82f * (0.6f * a + 0.4f * b))
                    val x = i * (bw + gap)
                    val played = (i + 0.5f) / n <= p
                    drawRoundRect(
                        if (played) primary else Color.White.copy(alpha = 0.30f),
                        Offset(x, (hh - bh) / 2f), Size(bw, bh), CornerRadius(bw / 2f)
                    )
                }
                drawCircle(primary.copy(alpha = 0.35f), 9.dp.toPx(), Offset(px, cy))
                drawCircle(Color.White, 4.5.dp.toPx(), Offset(px, cy))
            }
            SeekKind.TICKS -> {
                val n = 44
                val gap = 3.dp.toPx()
                val bw = ((w - gap * (n - 1)) / n).coerceAtLeast(1f)
                for (i in 0 until n) {
                    val f = (i + 0.5f) / n
                    val near = (1f - (abs(f - p) * 14f)).coerceIn(0f, 1f)
                    val bh = hh * (0.38f + 0.5f * near)
                    val x = i * (bw + gap)
                    drawRoundRect(
                        if (f <= p) Brush.verticalGradient(listOf(secondary, primary)) else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.28f))),
                        Offset(x, (hh - bh) / 2f), Size(bw, bh), CornerRadius(bw / 2f)
                    )
                }
            }
            SeekKind.SINE -> {
                val amp = 6.dp.toPx()
                val path = Path()
                path.moveTo(0f, cy)
                var x = 0f
                while (x <= px) {
                    path.lineTo(x, cy + sin(x / w * 2f * PI.toFloat() * 7f) * amp)
                    x += 4f
                }
                drawLine(dim, Offset(px, cy), Offset(w, cy), 2.dp.toPx(), StrokeCap.Round)
                drawPath(
                    path,
                    Brush.horizontalGradient(listOf(secondary, primary), startX = 0f, endX = w),
                    style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                )
                val ty = cy + sin(px / w * 2f * PI.toFloat() * 7f) * amp
                drawCircle(primary.copy(alpha = 0.3f), 11.dp.toPx(), Offset(px, ty))
                drawCircle(Color.White, 5.5.dp.toPx(), Offset(px, ty))
            }
            SeekKind.GOLD -> {
                drawLine(primary.copy(alpha = 0.28f), Offset(0f, cy), Offset(w, cy), 1.5.dp.toPx())
                drawLine(primary, Offset(0f, cy), Offset(px, cy), 2.5.dp.toPx())
                val r = 7.dp.toPx()
                val d = Path()
                d.moveTo(px, cy - r); d.lineTo(px + r, cy); d.lineTo(px, cy + r); d.lineTo(px - r, cy); d.close()
                drawPath(d, secondary)
                drawPath(d, Color.White.copy(alpha = 0.85f), style = Stroke(1.2f))
            }
            SeekKind.NEUMORPH -> {
                val th = 9.dp.toPx()
                drawRoundRect(Color.Black.copy(alpha = 0.38f), Offset(0f, cy - th / 2f), Size(w, th), CornerRadius(th / 2f))
                drawRoundRect(Color.White.copy(alpha = 0.06f), Offset(0f, cy - th / 2f), Size(w, th), CornerRadius(th / 2f), style = Stroke(1f))
                if (px > 0f) drawRoundRect(primary.copy(alpha = 0.85f), Offset(0f, cy - th / 2f), Size(px, th), CornerRadius(th / 2f))
                drawCircle(Color.Black.copy(alpha = 0.35f), 12.dp.toPx(), Offset(px + 1.5f, cy + 2.5f))
                drawCircle(Brush.verticalGradient(listOf(Color(0xFFF1F5F9), Color(0xFFB6C0D2)), startY = cy - 11.dp.toPx(), endY = cy + 11.dp.toPx()), 11.dp.toPx(), Offset(px, cy))
            }
        }
    }
}

/** شريط تقدّم رفيع للمشغل المصغر (ليزر في السايبر). */
@Composable
fun ThemedMiniProgress(progress: Float, modifier: Modifier = Modifier) {
    val s = LocalSpider.current
    val laser = s.theme.seek == SeekKind.LASER
    val p = progress.coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().height(if (laser) 3.dp else 2.dp).background(Color.White.copy(alpha = 0.12f))) {
        Box(
            Modifier.fillMaxWidth(p).fillMaxHeight().background(
                if (laser) Brush.horizontalGradient(listOf(s.secondary, s.primary)) else Brush.horizontalGradient(listOf(s.primary, s.primary))
            )
        )
    }
}

// ───────────────────────── زر التشغيل (لكل ثيم شكل) ─────────────────────────

@Composable
fun ThemedPlayButton(isPlaying: Boolean, onClick: () -> Unit, size: Dp = 64.dp, modifier: Modifier = Modifier) {
    val s = LocalSpider.current
    val haptic = rememberHaptic()
    val icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
    val iconSize = size * 0.55f
    val click = { haptic(); onClick() }
    when (s.theme) {
        SpiderLayoutTheme.NOIR_VINYL -> Box(
            modifier.size(size).shadow(10.dp, CircleShape, ambientColor = s.primary, spotColor = s.primary)
                .clip(CircleShape).background(Color.Black).border(2.dp, s.primary, CircleShape).clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = s.primary, modifier = Modifier.size(iconSize)) }
        SpiderLayoutTheme.CRIMSON_AURA -> Box(
            modifier.size(size).shadow(16.dp, CircleShape, ambientColor = s.primary, spotColor = s.primary)
                .clip(CircleShape).background(Brush.radialGradient(listOf(s.secondary, s.primary)))
                .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape).clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(iconSize)) }
        SpiderLayoutTheme.CYBER_DECK, SpiderLayoutTheme.NEON_MAGENTA -> Box(
            modifier.size(size).clip(CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp))
                .background(s.primary.copy(alpha = 0.16f))
                .border(1.5.dp, s.primary, CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)).clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = s.primary, modifier = Modifier.size(iconSize)) }
        SpiderLayoutTheme.MIDNIGHT_GOLD -> Box(
            modifier.size(size).clip(CutCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(s.secondary, s.primary)))
                .clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Color(0xFF0A1226), modifier = Modifier.size(iconSize)) }
        SpiderLayoutTheme.EMERALD_VELVET -> Box(
            modifier.size(size).clip(CircleShape)
                .background(Brush.linearGradient(listOf(s.secondary, s.primary))).clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Color(0xFF03241B), modifier = Modifier.size(iconSize)) }
        SpiderLayoutTheme.OCEAN_ABYSS -> Box(
            modifier.size(size).shadow(10.dp, CircleShape, ambientColor = s.primary, spotColor = s.primary)
                .clip(CircleShape).background(Brush.linearGradient(listOf(s.primary, s.secondary))).clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Color(0xFF032B38), modifier = Modifier.size(iconSize)) }
        SpiderLayoutTheme.NEUMORPH_MINIMAL -> Box(
            modifier.size(size).shadow(12.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFF323B52), Color(0xFF1B2130))))
                .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape).clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = s.primary, modifier = Modifier.size(iconSize)) }
        SpiderLayoutTheme.AMBER_STUDIO -> Box(
            modifier.size(size).clip(CircleShape).background(s.primary).clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(iconSize)) }
        else -> Box(
            modifier.size(size).clip(CircleShape).background(Color.White).clickable { click() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Color(0xFF111318), modifier = Modifier.size(iconSize)) }
    }
}

// ───────────────────────── عرض الغلاف (متراكب / ذهبي / حلقة) ─────────────────────────

/** زوايا ذهبية على شكل حرف L في الأركان الأربعة. */
fun Modifier.goldCorners(color: Color, inset: Dp = 0.dp, len: Dp = 22.dp): Modifier = this.drawWithContent {
    drawContent()
    val i = inset.toPx()
    val l = len.toPx()
    val sw = 2.5.dp.toPx()
    val w = size.width
    val h = size.height
    drawLine(color, Offset(i, i), Offset(i + l, i), sw); drawLine(color, Offset(i, i), Offset(i, i + l), sw)
    drawLine(color, Offset(w - i, i), Offset(w - i - l, i), sw); drawLine(color, Offset(w - i, i), Offset(w - i, i + l), sw)
    drawLine(color, Offset(i, h - i), Offset(i + l, h - i), sw); drawLine(color, Offset(i, h - i), Offset(i, h - i - l), sw)
    drawLine(color, Offset(w - i, h - i), Offset(w - i - l, h - i), sw); drawLine(color, Offset(w - i, h - i), Offset(w - i, h - i - l), sw)
}

/** غلاف بطبقات خلفية متراكبة. rotated=true لوهج الغروب، false للزمرد. */
@Composable
fun StackedArt(item: MediaItemModel, rotated: Boolean, modifier: Modifier = Modifier, side: Dp = 232.dp) {
    val s = LocalSpider.current
    Box(modifier.fillMaxWidth().height(side + 52.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(side).offset(x = if (rotated) 16.dp else 0.dp, y = if (rotated) 10.dp else (-34).dp)
                .graphicsLayer { rotationZ = if (rotated) 8f else 0f; scaleX = if (rotated) 0.92f else 0.82f; scaleY = if (rotated) 0.92f else 0.82f; alpha = 0.55f }
                .clip(RoundedCornerShape(30.dp))
                .background(Brush.linearGradient(listOf(s.secondary.copy(alpha = 0.7f), s.primary.copy(alpha = 0.3f))))
        )
        Box(
            Modifier.size(side).offset(x = if (rotated) (-14).dp else 0.dp, y = if (rotated) 6.dp else (-17).dp)
                .graphicsLayer { rotationZ = if (rotated) -7f else 0f; scaleX = if (rotated) 0.95f else 0.91f; scaleY = if (rotated) 0.95f else 0.91f; alpha = 0.75f }
                .clip(RoundedCornerShape(30.dp))
                .background(Brush.linearGradient(listOf(s.primary.copy(alpha = 0.7f), s.secondary.copy(alpha = 0.3f))))
        )
        GlassCard(Modifier.size(side).offset(y = if (rotated) 0.dp else 8.dp), cornerRadius = 30.dp, fillAlpha = 0.2f) {
            Box(Modifier.fillMaxSize()) {
                MediaThumbnailBox(item, Modifier.fillMaxSize(), 30, 512)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, s.primary.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.45f)))))
            }
        }
    }
}

/** غلاف داخل إطار ذهبي مزدوج مع زوايا مذهّبة. */
@Composable
fun GoldFramedArt(item: MediaItemModel, modifier: Modifier = Modifier, side: Dp = 280.dp) {
    val s = LocalSpider.current
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(side)
                .border(1.5.dp, s.primary, CutCornerShape(16.dp))
                .padding(8.dp)
                .border(0.8.dp, s.primary.copy(alpha = 0.45f), CutCornerShape(10.dp))
                .padding(8.dp)
                .goldCorners(s.secondary)
                .clip(CutCornerShape(8.dp))
        ) { MediaThumbnailBox(item, Modifier.fillMaxSize(), 0, 512) }
    }
}

/** غلاف دائري بحلقة تقدّم حوله (نيومورفيزم). */
@Composable
fun RingArt(item: MediaItemModel, progress: Float, size: Dp, modifier: Modifier = Modifier) {
    val s = LocalSpider.current
    val ringSide = size
    Box(
        modifier.size(ringSide)
            .shadow(14.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(s.theme.cardTop, s.theme.cardBottom))),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = (ringSide.toPx() * 0.026f).coerceAtLeast(3f)
            val inset = stroke / 2f + 2.dp.toPx()
            val dia = this.size.minDimension - inset * 2f
            drawArc(Color.White.copy(alpha = 0.08f), -90f, 360f, false, Offset(inset, inset), Size(dia, dia), style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(s.primary, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), Size(dia, dia), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        MediaThumbnailBox(item, Modifier.size(ringSide * 0.76f).clip(CircleShape), 400, 512)
    }
}


/**
 * ضغط متحرك يختلف حسب عائلة الثيم (يتوقف تلقائياً مع AMOLED أو توفير البطارية):
 * زجاجي: نابض مرن + لمعان • نيون: خاطف + نبضة توهج • كلاسيكي/ملكي: EaseOutCubic + حد متدرج • ناعم/محيط: انغماس للداخل.
 */
fun Modifier.themedPress(active: Boolean = false, onClick: () -> Unit): Modifier = composed {
    val s = LocalSpider.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val on = !(s.saver || s.amoled)
    val th = s.theme
    val neon = th == SpiderLayoutTheme.CYBER_DECK || th == SpiderLayoutTheme.NEON_MAGENTA
    val soft = th == SpiderLayoutTheme.NEUMORPH_MINIMAL || th == SpiderLayoutTheme.OCEAN_ABYSS
    val classic = th == SpiderLayoutTheme.MIDNIGHT_GOLD || th == SpiderLayoutTheme.EMERALD_VELVET ||
        th == SpiderLayoutTheme.AMBER_STUDIO || th == SpiderLayoutTheme.CLASSIC_VINYL
    val target = if (pressed && on) (if (soft) 0.96f else if (neon) 0.97f else if (classic) 0.98f else 0.95f) else 1f
    val scale by animateFloatAsState(
        target,
        animationSpec = when {
            neon -> tween(70, easing = LinearEasing)
            classic -> tween(180, easing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f))   // EaseOutCubic
            soft -> tween(240, easing = FastOutSlowInEasing)
            else -> spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        },
        label = "press"
    )
    val glowAnim = if (active && on) {
        val tr = rememberInfiniteTransition(label = "pulse")
        tr.animateFloat(
            0.25f, 1f,
            infiniteRepeatable(tween(if (neon) 700 else 1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow"
        ).value
    } else 0f
    val primary = s.primary
    val secondary = s.secondary
    this
        .graphicsLayer { scaleX = scale; scaleY = scale; if (soft && pressed && on) alpha = 0.9f }
        .drawBehind {
            if (glowAnim > 0f) {
                val c = if (classic) secondary else primary
                val w = if (neon) 2.5.dp.toPx() * glowAnim + 1f else 1.5.dp.toPx()
                drawRoundRect(
                    c.copy(alpha = if (neon) glowAnim else 0.25f + 0.35f * glowAnim),
                    cornerRadius = CornerRadius(14.dp.toPx()), style = Stroke(w)
                )
            }
        }
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}
