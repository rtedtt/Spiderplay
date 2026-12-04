package com.rtedtt.spiderplay

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// هندسة المجسّم (كل القيم نسبة من ضلع المربع الكلي):
//   مركز الأسطوانة (0.38, 0.56) • نصف القطر 0.37
//   محور الذراع (0.92, 0.06) • طول الذراع 0.45 • زاوية الأساس 15°
//   الزاوية المضافة: +16° (تشغيل → الإبرة على الأخدود الخارجي) / -24° (إيقاف → الذراع على الحامل)
private const val ARM_BASE_DEG = 15f
private const val ARM_PLAY_DEG = 16f
private const val ARM_REST_DEG = -24f
private const val ARM_LENGTH = 0.45f

/**
 * أسطوانة فينيل دوّارة (غلاف في المنتصف + أخاديد + لمعان + سحب للتقديم)
 * مع ذراع جرامافون معدنية بحرف S ومحور وثقل موازن ورأس وإبرة متوهجة.
 * الذراع تنزل على الأسطوانة عند التشغيل وترتفع وترجع لحاملها عند الإيقاف.
 */
@Composable
fun VinylTurntableWithTonearm(
    item: MediaItemModel,
    isPlaying: Boolean,
    progress: Float,
    onSeekBy: (Long) -> Unit,
    modifier: Modifier = Modifier,
    rim: Color = LocalSpider.current.primary,
    labelTint: Color? = null
) {
    val saver = LocalSpider.current.saver
    var angle by remember { mutableFloatStateOf(0f) }
    var scratching by remember { mutableStateOf(false) }
    var lastTouch by remember { mutableFloatStateOf(0f) }
    val seekBy by rememberUpdatedState(onSeekBy)

    // دوران متصل (لا يرجع للصفر عند الإيقاف)
    LaunchedEffect(isPlaying, scratching, saver) {
        if (isPlaying && !scratching && !saver) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) angle = (angle + (now - last) / 1_000_000_000f * 70f) % 360f
                    last = now
                }
            }
        }
    }
    val armBase by animateFloatAsState(
        targetValue = if (isPlaying) ARM_PLAY_DEG else ARM_REST_DEG,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "tonearm"
    )

    BoxWithConstraints(modifier.aspectRatio(1f)) {
        val side = maxWidth
        val d = side * 0.74f

        Box(
            Modifier
                .offset(x = side * 0.01f, y = side * 0.19f)
                .size(d)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { o ->
                            scratching = true
                            lastTouch = atan2(o.y - size.height / 2f, o.x - size.width / 2f)
                        },
                        onDragEnd = { scratching = false },
                        onDragCancel = { scratching = false },
                        onDrag = { change, _ ->
                            change.consume()
                            val ang = atan2(change.position.y - size.height / 2f, change.position.x - size.width / 2f)
                            var dl = ang - lastTouch
                            if (dl > PI.toFloat()) dl -= (2.0 * PI).toFloat()
                            if (dl < -PI.toFloat()) dl += (2.0 * PI).toFloat()
                            lastTouch = ang
                            angle = (angle + Math.toDegrees(dl.toDouble()).toFloat()) % 360f
                            seekBy(((dl / (2f * PI.toFloat())) * 30_000f).toLong())
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            // الجزء الدوّار: الأخاديد + الغلاف
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = this.size.minDimension / 2f
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0xFF23262F), Color(0xFF0A0B0F), Color(0xFF181B22)), center = center, radius = r),
                        r
                    )
                    var k = 0
                    var f = 0.97f
                    while (f > 0.42f) {
                        drawCircle(Color.White.copy(alpha = if (k % 4 == 0) 0.085f else 0.03f), r * f, style = Stroke(1f))
                        f -= 0.026f
                        k++
                    }
                    drawCircle(Color.Black.copy(alpha = 0.5f), r * 0.66f, style = Stroke(2.dp.toPx()))
                }
                Box(
                    Modifier.size(d * 0.38f).clip(CircleShape).border(2.dp, rim, CircleShape)
                ) {
                    MediaThumbnailBox(item, Modifier.fillMaxSize(), 400, 400)
                    if (labelTint != null) Box(Modifier.fillMaxSize().background(labelTint.copy(alpha = 0.30f)))
                }
                Box(
                    Modifier.size(d * 0.04f).clip(CircleShape).background(Color(0xFF0B0D13))
                        .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                )
            }
            // اللمعان والحافة المضيئة (ثابتة لا تدور)
            Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2f
                drawCircle(
                    Brush.sweepGradient(
                        listOf(
                            Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Transparent,
                            Color.White.copy(alpha = 0.12f), Color.Transparent, Color.Transparent
                        ),
                        center = center
                    ),
                    r * 0.97f
                )
                if (!saver) drawCircle(rim.copy(alpha = if (isPlaying) 0.20f else 0.08f), r * 1.01f, style = Stroke(10.dp.toPx()))
                drawCircle(rim.copy(alpha = if (isPlaying) 0.85f else 0.30f), r, style = Stroke(2.dp.toPx()))
            }
        }

        // الذراع
        Canvas(Modifier.fillMaxSize()) {
            val theta = armBase + if (isPlaying) 6f * progress.coerceIn(0f, 1f) else 0f
            drawTonearm(theta, isPlaying, rim, !saver)
        }
    }
}

private fun DrawScope.drawTonearm(theta: Float, isPlaying: Boolean, accent: Color, glow: Boolean) {
    val s = size.minDimension
    val pivot = Offset(s * 0.92f, s * 0.06f)

    // حامل الراحة (حيث ترتاح الإبرة عند الإيقاف)
    val rr = Math.toRadians((ARM_BASE_DEG + ARM_REST_DEG).toDouble())
    val restTip = Offset(pivot.x - (s * ARM_LENGTH * sin(rr)).toFloat(), pivot.y + (s * ARM_LENGTH * cos(rr)).toFloat())
    drawRoundRect(
        Color(0xFF2A2D36), Offset(restTip.x - 0.022f * s, restTip.y - 0.008f * s),
        Size(0.046f * s, 0.062f * s), CornerRadius(0.012f * s)
    )
    drawRoundRect(
        Color(0xFF8A90A0), Offset(restTip.x - 0.022f * s, restTip.y - 0.008f * s),
        Size(0.046f * s, 0.062f * s), CornerRadius(0.012f * s), style = Stroke(0.004f * s)
    )

    // قاعدة المحور
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFE5E7EB), Color(0xFF6B7280)), center = pivot, radius = 0.07f * s),
        0.065f * s, pivot
    )
    drawCircle(Color(0xFF111318), 0.032f * s, pivot)
    drawCircle(Color(0xFF9CA3AF), 0.032f * s, pivot, style = Stroke(0.006f * s))

    // الذراع كاملة تدور حول المحور
    rotate(degrees = ARM_BASE_DEG + theta, pivot = pivot) {
        // الثقل الموازن
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFFC3C8D2), Color(0xFF5B6270)), startY = pivot.y - 0.17f * s, endY = pivot.y - 0.06f * s),
            Offset(pivot.x - 0.04f * s, pivot.y - 0.17f * s), Size(0.08f * s, 0.11f * s), CornerRadius(0.015f * s)
        )
        drawRect(Color.Black.copy(alpha = 0.35f), Offset(pivot.x - 0.04f * s, pivot.y - 0.125f * s), Size(0.08f * s, 0.006f * s))
        drawRect(Color.Black.copy(alpha = 0.35f), Offset(pivot.x - 0.04f * s, pivot.y - 0.105f * s), Size(0.08f * s, 0.006f * s))

        // العمود بحرف S
        val path = Path().apply {
            moveTo(pivot.x, pivot.y)
            cubicTo(
                pivot.x + 0.055f * s, pivot.y + 0.13f * s,
                pivot.x - 0.055f * s, pivot.y + 0.24f * s,
                pivot.x, pivot.y + 0.36f * s
            )
        }
        translate(0.008f * s, 0.012f * s) {
            drawPath(path, Color.Black.copy(alpha = 0.35f), style = Stroke(0.024f * s, cap = StrokeCap.Round))
        }
        drawPath(
            path,
            Brush.horizontalGradient(
                listOf(Color(0xFF9097A6), Color(0xFFF4F6FA), Color(0xFF7C8494)),
                startX = pivot.x - 0.06f * s, endX = pivot.x + 0.06f * s
            ),
            style = Stroke(0.022f * s, cap = StrokeCap.Round)
        )

        // رأس الإبرة
        drawRoundRect(Color(0xFF20232B), Offset(pivot.x - 0.024f * s, pivot.y + 0.35f * s), Size(0.048f * s, 0.07f * s), CornerRadius(0.01f * s))
        drawRect(accent, Offset(pivot.x - 0.024f * s, pivot.y + 0.35f * s), Size(0.048f * s, 0.008f * s))

        // الإبرة المتوهجة
        val tip = Offset(pivot.x, pivot.y + ARM_LENGTH * s)
        drawLine(Color(0xFFD1D5DB), Offset(pivot.x, pivot.y + 0.42f * s), tip, 0.006f * s, StrokeCap.Round)
        if (isPlaying && glow) {
            drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.75f), Color.Transparent), center = tip, radius = 0.05f * s),
                0.05f * s, tip
            )
        }
        drawCircle(if (isPlaying) accent else Color(0xFF6B7280), 0.011f * s, tip)
    }
}
