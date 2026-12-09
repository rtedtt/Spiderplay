@file:kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.rtedtt.spiderplay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// ───────────────────────── الخلفيات ─────────────────────────

@Composable
fun ThemedBackground(
    primary: Color,
    secondary: Color,
    content: @Composable BoxScope.() -> Unit
) {
    val s = LocalSpider.current
    val t = s.theme
    if (s.amoled) {
        Box(Modifier.fillMaxSize().background(Color(0xFF000000)), content = content)
        return
    }
    when (t) {
        SpiderLayoutTheme.VISION_GLASS -> GlassAmbientBackground(primary, secondary, content)
        SpiderLayoutTheme.CYBER_DECK -> Box(Modifier.fillMaxSize().background(Color(0xFF04060C))) {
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
        else -> Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.bgTop, t.bgMid, t.bgBottom)))
        ) {
            Canvas(Modifier.fillMaxSize()) { drawThemeDecor(s) }
            content()
        }
    }
}

private fun DrawScope.glow(c: Color, cx: Float, cy: Float, r: Float, a: Float) {
    drawCircle(
        brush = Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), center = Offset(cx, cy), radius = r),
        radius = r, center = Offset(cx, cy)
    )
}

private fun DrawScope.waveLine(baseY: Float, amp: Float, cycles: Float, phase: Float, color: Color, width: Float) {
    val p = Path()
    p.moveTo(0f, baseY)
    var x = 0f
    while (x <= size.width) {
        p.lineTo(x, baseY + sin(x / size.width * 2f * PI.toFloat() * cycles + phase) * amp)
        x += 8f
    }
    drawPath(p, color, style = Stroke(width))
}

private fun DrawScope.drawThemeDecor(s: SpiderSettings) {
    val w = size.width
    val h = size.height
    val p = s.primary
    val q = s.secondary
    val light = !s.saver
    when (s.theme) {
        SpiderLayoutTheme.NOIR_VINYL -> {
            glow(p, w * 0.5f, h * 0.30f, w * 0.95f, if (light) 0.22f else 0.12f)
            if (light) {
                for (i in 0..4) {
                    val path = Path()
                    path.moveTo(-20f, h * (0.15f + i * 0.17f))
                    path.cubicTo(w * 0.3f, h * (0.05f + i * 0.17f), w * 0.6f, h * (0.35f + i * 0.17f), w + 20f, h * (0.2f + i * 0.17f))
                    drawPath(path, p.copy(alpha = 0.07f), style = Stroke(1.5f))
                }
            }
        }
        SpiderLayoutTheme.CRIMSON_AURA -> {
            glow(q, w * 0.5f, h * 1.02f, w * 1.2f, 0.42f)
            glow(p, w * 0.1f, h * 0.12f, w * 0.9f, 0.28f)
            if (light) glow(Color(0xFFFFD6A5), w * 0.9f, h * 0.45f, w * 0.5f, 0.07f)
        }
        SpiderLayoutTheme.MIDNIGHT_GOLD -> {
            glow(p, w * 0.5f, 0f, w * 0.9f, 0.14f)
            if (light) {
                var x = -h
                while (x < w) {
                    drawLine(p.copy(alpha = 0.05f), Offset(x, 0f), Offset(x + h, h), 1f)
                    x += 38.dp.toPx()
                }
            }
            drawLine(p.copy(alpha = 0.6f), Offset(0f, 1.5f), Offset(w, 1.5f), 3f)
        }
        SpiderLayoutTheme.EMERALD_VELVET -> {
            glow(p, w * 0.9f, h * 0.10f, w * 0.8f, 0.20f)
            glow(q, w * 0.05f, h * 0.70f, w * 0.8f, 0.10f)
        }
        SpiderLayoutTheme.OCEAN_ABYSS -> {
            glow(p, w * 0.8f, h * 0.05f, w * 0.9f, 0.20f)
            if (light) {
                waveLine(h * 0.86f, 16.dp.toPx(), 2.2f, 0f, p.copy(alpha = 0.16f), 3f)
                waveLine(h * 0.90f, 12.dp.toPx(), 3.1f, 1.6f, q.copy(alpha = 0.14f), 2.5f)
                waveLine(h * 0.94f, 10.dp.toPx(), 1.7f, 3.1f, Color.White.copy(alpha = 0.08f), 2f)
            }
        }
        SpiderLayoutTheme.NEUMORPH_MINIMAL -> glow(Color.White, w * 0.2f, 0f, w * 0.9f, 0.05f)
        SpiderLayoutTheme.LAVENDER_GLASS -> {
            glow(q, w * 0.85f, h * 0.12f, w * 0.8f, 0.40f)
            glow(Color(0xFF6D8BFF), w * 0.10f, h * 0.50f, w * 0.85f, 0.30f)
            if (light) glow(p, w * 0.7f, h * 0.90f, w * 0.7f, 0.28f)
        }
        SpiderLayoutTheme.AMBER_STUDIO -> glow(p, w * 0.95f, 0f, w * 0.8f, 0.10f)
        SpiderLayoutTheme.NEON_MAGENTA -> {
            glow(p, w * 0.1f, h * 0.10f, w * 0.9f, 0.26f)
            glow(q, w * 0.95f, h * 0.80f, w * 0.9f, 0.24f)
        }
        else -> {}
    }
}

// ───────────────────────── شريط التنقل السفلي (لكل ثيم شكل) ─────────────────────────

private val navItems = listOf(
    Icons.Rounded.Home to "الرئيسية",
    Icons.Rounded.Movie to "فيديو",
    Icons.Rounded.MusicNote to "موسيقى",
    Icons.Rounded.Folder to "المجلدات",
    Icons.Rounded.Cloud to "أونلاين",
    Icons.Rounded.Apps to "الأدوات"
)

@Composable
fun ThemedBottomBar(selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val s = LocalSpider.current
    val t = s.theme
    val haptic = rememberHaptic()
    when (t.nav) {
        NavKind.CAPSULE -> GlassCard(
            modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().height(58.dp),
            cornerRadius = 29.dp, fillAlpha = 0.25f, solidBackdrop = true
        ) {
            Row(Modifier.fillMaxSize(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                navItems.forEachIndexed { idx, p ->
                    val active = selectedIndex == idx
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .background(if (active) s.primary.copy(alpha = 0.22f) else Color.Transparent)
                            .themedPress(selectedIndex == idx) { haptic(); onSelect(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            p.first, p.second,
                            tint = if (active) s.primary else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(if (active) 27.dp else 24.dp)
                        )
                    }
                }
            }
        }
        NavKind.HUD -> Row(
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
                        .themedPress(selectedIndex == idx) { haptic(); onSelect(idx) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(p.first, p.second, tint = if (active) s.primary else Color.White.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                    Text(p.second, color = if (active) s.primary else Color.White.copy(alpha = 0.55f), fontSize = 9.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                }
            }
        }
        NavKind.RACK -> Row(
            modifier = modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFF5A3D24), Color(0xFF2A1A0E))))
                .border(1.dp, Color(0xFFD4B06A).copy(alpha = 0.6f))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            navItems.forEachIndexed { idx, p ->
                val active = selectedIndex == idx
                Column(
                    Modifier.weight(1f).themedPress(selectedIndex == idx) { haptic(); onSelect(idx) },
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
        NavKind.FLAT -> Row(
            modifier = modifier.fillMaxWidth().background(Color.Black)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            navItems.forEachIndexed { idx, p ->
                val active = selectedIndex == idx
                Column(
                    Modifier.weight(1f).themedPress(selectedIndex == idx) { haptic(); onSelect(idx) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(p.first, p.second, tint = if (active) Color.White else Color.White.copy(alpha = 0.45f), modifier = Modifier.size(22.dp))
                    if (active) Text(p.second, color = Color.White, fontSize = 10.sp)
                }
            }
        }
        // نوار: لوحة أيقونات سوداء بنهاية مستديرة، العنصر النشط قرمزي متوهج
        NavKind.NOIR_DOCK -> Row(
            modifier = modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF110A0C), Color(0xFF000000))))
                .border(1.dp, s.primary.copy(alpha = 0.28f), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            navItems.forEachIndexed { idx, p ->
                val active = selectedIndex == idx
                Column(
                    Modifier.weight(1f).themedPress(selectedIndex == idx) { haptic(); onSelect(idx) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(p.first, p.second, tint = if (active) s.primary else Color.White.copy(alpha = 0.55f), modifier = Modifier.size(23.dp))
                    Text(p.second, color = if (active) s.primary else Color.White.copy(alpha = 0.5f), fontSize = 10.sp, maxLines = 1)
                    Spacer(Modifier.height(3.dp))
                    Box(
                        Modifier.size(width = if (active) 16.dp else 0.dp, height = 3.dp).clip(CircleShape)
                            .background(s.primary)
                    )
                }
            }
        }
        // وهج الغروب: شريط زجاجي مع زر دائري مضيء في المنتصف
        NavKind.CENTER_ACTION -> GlassCard(
            modifier = modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().height(62.dp),
            cornerRadius = 31.dp, fillAlpha = 0.30f, solidBackdrop = true
        ) {
            Row(Modifier.fillMaxSize(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                navItems.forEachIndexed { idx, p ->
                    val active = selectedIndex == idx
                    if (idx == 2) {
                        Box(
                            Modifier.offset(y = (-8).dp).size(54.dp)
                                .shadow(14.dp, CircleShape, ambientColor = s.primary, spotColor = s.primary)
                                .clip(CircleShape)
                                .background(Brush.radialGradient(listOf(s.secondary, s.primary, Color(0xFF7A1410))))
                                .border(if (active) 2.dp else 1.dp, Color.White.copy(alpha = if (active) 0.9f else 0.4f), CircleShape)
                                .themedPress(selectedIndex == idx) { haptic(); onSelect(idx) },
                            contentAlignment = Alignment.Center
                        ) { Icon(p.first, p.second, tint = Color.White, modifier = Modifier.size(28.dp)) }
                    } else {
                        Box(Modifier.size(44.dp).themedPress(selectedIndex == idx) { haptic(); onSelect(idx) }, contentAlignment = Alignment.Center) {
                            Icon(p.first, p.second, tint = if (active) s.secondary else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(if (active) 26.dp else 23.dp))
                        }
                    }
                }
            }
        }
        // ملكي: شريط كحلي بخط ذهبي علوي وإطار هندسي للعنصر النشط
        NavKind.GOLD_BAR -> Row(
            modifier = modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFF0D1730), Color(0xFF060B18))))
                .border(1.dp, s.primary.copy(alpha = 0.55f))
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            navItems.forEachIndexed { idx, p ->
                val active = selectedIndex == idx
                Column(
                    Modifier.weight(1f).themedPress(selectedIndex == idx) { haptic(); onSelect(idx) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(width = 40.dp, height = 30.dp)
                            .clip(CutCornerShape(7.dp))
                            .background(if (active) s.primary.copy(alpha = 0.16f) else Color.Transparent)
                            .border(if (active) 1.2.dp else 0.dp, if (active) s.primary else Color.Transparent, CutCornerShape(7.dp)),
                        contentAlignment = Alignment.Center
                    ) { Icon(p.first, p.second, tint = if (active) s.primary else Color.White.copy(alpha = 0.55f), modifier = Modifier.size(20.dp)) }
                    Text(p.second, color = if (active) s.primary else Color.White.copy(alpha = 0.5f), fontSize = 9.sp, fontFamily = FontFamily.Serif, maxLines = 1)
                }
            }
        }
        // زمرد: بطاقة متراكبة، العنصر النشط يتمدد ويظهر اسمه
        NavKind.EMERALD_TABS -> GlassCard(
            modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().height(58.dp),
            cornerRadius = 22.dp, fillAlpha = 0.25f, solidBackdrop = true
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                navItems.forEachIndexed { idx, p ->
                    val active = selectedIndex == idx
                    Row(
                        Modifier.weight(if (active) 2.1f else 1f).height(42.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) s.primary else Color.Transparent)
                            .themedPress(selectedIndex == idx) { haptic(); onSelect(idx) },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(p.first, p.second, tint = if (active) Color(0xFF03241B) else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
                        if (active) {
                            Spacer(Modifier.width(5.dp))
                            Text(p.second, color = Color(0xFF03241B), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
        // محيط: كبسولة عائمة، العنصر النشط فقاعة تركوازية
        NavKind.WAVE_PILL -> GlassCard(
            modifier = modifier.padding(horizontal = 22.dp, vertical = 10.dp).fillMaxWidth().height(60.dp),
            cornerRadius = 30.dp, fillAlpha = 0.30f, solidBackdrop = true
        ) {
            Row(Modifier.fillMaxSize(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                navItems.forEachIndexed { idx, p ->
                    val active = selectedIndex == idx
                    Box(
                        Modifier.size(if (active) 46.dp else 40.dp).clip(CircleShape)
                            .background(if (active) Brush.linearGradient(listOf(s.primary, s.secondary)) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                            .themedPress(selectedIndex == idx) { haptic(); onSelect(idx) },
                        contentAlignment = Alignment.Center
                    ) { Icon(p.first, p.second, tint = if (active) Color(0xFF032B38) else Color.White.copy(alpha = 0.75f), modifier = Modifier.size(24.dp)) }
                }
            }
        }
        // نيومورفيزم: شريط ناعم بارز، العنصر النشط "مضغوط"
        NavKind.NEUMORPH -> {
            val shape = RoundedCornerShape(30.dp)
            Row(
                modifier = modifier.padding(horizontal = 18.dp, vertical = 10.dp).fillMaxWidth().height(62.dp)
                    .shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(t.cardTop, t.cardBottom)))
                    .border(1.dp, Color.White.copy(alpha = 0.07f), shape),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
            ) {
                navItems.forEachIndexed { idx, p ->
                    val active = selectedIndex == idx
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .background(
                                if (active) Brush.verticalGradient(listOf(Color(0xFF141925), Color(0xFF222A3A)))
                                else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                            )
                            .themedPress(selectedIndex == idx) { haptic(); onSelect(idx) },
                        contentAlignment = Alignment.Center
                    ) { Icon(p.first, p.second, tint = if (active) s.primary else Color.White.copy(alpha = 0.55f), modifier = Modifier.size(23.dp)) }
                }
            }
        }
        // تبويب نظيف: أيقونة + اسم + مؤشر علوي بلون التمييز
        NavKind.UNDERLINE -> Row(
            modifier = modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(t.cardTop.copy(alpha = 0.98f), t.bgBottom)))
                .border(1.dp, Color.White.copy(alpha = 0.06f))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            navItems.forEachIndexed { idx, p ->
                val active = selectedIndex == idx
                Column(
                    Modifier.weight(1f).themedPress(selectedIndex == idx) { haptic(); onSelect(idx) }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(width = if (active) 22.dp else 0.dp, height = 2.dp).background(s.primary))
                    Spacer(Modifier.height(4.dp))
                    Icon(p.first, p.second, tint = if (active) s.primary else Color.White.copy(alpha = 0.5f), modifier = Modifier.size(22.dp))
                    Text(p.second, color = if (active) s.primary else Color.White.copy(alpha = 0.5f), fontSize = 10.sp, maxLines = 1)
                }
            }
        }
    }
}

// ───────────────────────── مكونات رئيسية خاصة بالثيمات ─────────────────────────

/** عنوان تحريري على طريقة Noir. */
@Composable
fun EditorialHeader(count: Int) {
    val s = LocalSpider.current
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text("NOIR  •  MUSIC LIVES HERE", color = s.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(Modifier.height(6.dp))
        Text("اكتشف", color = Color.White, fontSize = 34.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium)
        Text("أصواتاً جديدة", color = s.primary, fontSize = 34.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Text("$count ملف على جهازك — موسيقى وفيديو لكل لحظة", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
    }
}

/** بطاقة مميزة مكدّسة (وهج الغروب / الزمرد). */
@Composable
fun StackedHero(item: MediaItemModel, onPlay: () -> Unit, rotated: Boolean) {
    val s = LocalSpider.current
    Box(Modifier.fillMaxWidth().height(262.dp)) {
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = if (rotated) 6.dp else 0.dp).fillMaxWidth(0.80f).height(210.dp)
                .graphicsLayer { rotationZ = if (rotated) -3f else 0f }
                .clip(RoundedCornerShape(30.dp))
                .background(Brush.linearGradient(listOf(s.secondary.copy(alpha = 0.55f), s.primary.copy(alpha = 0.25f))))
        )
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = 16.dp).fillMaxWidth(0.90f).height(210.dp)
                .graphicsLayer { rotationZ = if (rotated) 2.5f else 0f }
                .clip(RoundedCornerShape(30.dp))
                .background(Brush.linearGradient(listOf(s.primary.copy(alpha = 0.55f), s.secondary.copy(alpha = 0.22f))))
        )
        GlassCard(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(215.dp),
            cornerRadius = 30.dp, fillAlpha = 0.2f, onClick = onPlay
        ) {
            Box(Modifier.fillMaxSize()) {
                MediaThumbnailBox(item, Modifier.fillMaxSize(), 30)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, s.primary.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.85f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                    Text(item.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.basicMarquee())
                    Text("${item.subtitle} • ${formatDuration(item.durationMs)}", color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, maxLines = 1)
                }
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(16.dp).size(48.dp)
                        .shadow(12.dp, CircleShape, ambientColor = s.primary, spotColor = s.primary)
                        .clip(CircleShape).background(Brush.radialGradient(listOf(s.secondary, s.primary)))
                        .clickable { onPlay() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
            }
        }
    }
}

/** بطاقة مميزة بإطار ذهبي وزوايا مذهّبة (منتصف الليل الملكي). */
@Composable
fun FramedHero(item: MediaItemModel, onPlay: () -> Unit, onMv: () -> Unit) {
    val s = LocalSpider.current
    Box(
        Modifier.fillMaxWidth().height(222.dp)
            .border(1.5.dp, s.primary, CutCornerShape(14.dp))
            .padding(7.dp)
            .border(0.8.dp, s.primary.copy(alpha = 0.45f), CutCornerShape(9.dp))
            .padding(7.dp)
            .goldCorners(s.secondary)
            .clip(CutCornerShape(8.dp))
            .clickable { onPlay() }
    ) {
        MediaThumbnailBox(item, Modifier.fillMaxSize(), 0)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF060B18).copy(alpha = 0.92f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(if (item.isVideo) "◆ فيديو مميز" else "◆ مقطع مميز", color = s.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(4.dp))
            Text(item.title, color = Color.White, fontSize = 18.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.basicMarquee())
            Text("${item.subtitle} • ${formatDuration(item.durationMs)}", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1)
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (item.isVideo) {
                Box(
                    Modifier.clip(CutCornerShape(6.dp)).border(1.dp, s.primary, CutCornerShape(6.dp)).clickable { onMv() }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) { Text("MV", color = s.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            }
            Box(
                Modifier.clip(CutCornerShape(6.dp)).background(Brush.linearGradient(listOf(s.primary, s.secondary)))
                    .clickable { onPlay() }.padding(horizontal = 12.dp, vertical = 8.dp)
            ) { Icon(Icons.Rounded.PlayArrow, null, tint = Color(0xFF0A1226), modifier = Modifier.size(20.dp)) }
        }
    }
}

/** صف إحصاءات منظم (الزمرد الداكن). */
@Composable
fun StatsRow(total: Int, videos: Int, music: Int) {
    val s = LocalSpider.current
    val data = listOf(
        Triple(Icons.Rounded.LibraryMusic, "$total", "الكل"),
        Triple(Icons.Rounded.Movie, "$videos", "فيديو"),
        Triple(Icons.Rounded.MusicNote, "$music", "موسيقى")
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        data.forEach { d ->
            GlassCard(Modifier.weight(1f).height(78.dp), cornerRadius = 18.dp, fillAlpha = 0.2f) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(d.first, null, tint = s.secondary, modifier = Modifier.size(20.dp))
                    Text(d.second, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(d.third, color = s.primary, fontSize = 11.sp)
                }
            }
        }
    }
}

/** بطاقة نيومورفيزم مع حلقة تقدم حول الغلاف. */
@Composable
fun RingHero(item: MediaItemModel, progress: Float, isPlaying: Boolean, onPlay: () -> Unit, onToggle: () -> Unit) {
    val s = LocalSpider.current
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 28.dp, fillAlpha = 0.2f, onClick = onPlay) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            RingArt(item, progress, 112.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(if (item.isVideo) "فيديو مميز" else "مقطع مميز", color = s.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(item.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text("${item.subtitle} • ${formatDuration(item.durationMs)}", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
                Spacer(Modifier.height(10.dp))
                ThemedPlayButton(isPlaying = isPlaying, onClick = onToggle, size = 44.dp)
            }
        }
    }
}

// ───────────────────────── أقسام الصفحة الرئيسية (تتغير بالكامل حسب الثيم) ─────────────────────────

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
    val byKey = visible.associateBy { it.uniqueKey }
    val videos = visible.filter { it.isVideo }
    val music = visible.filter { !it.isVideo }
    val recent = historyKeys.mapNotNull { byKey[it] }.take(12)
    val mostPlayed = playCounts.entries.sortedByDescending { it.value }.mapNotNull { byKey[it.key] }.take(12)

    when (theme.home) {
        HomeKind.HUD -> {
            item("hdr_telemetry") { TelemetryBar(visible.size, freeStorageText(), battery) }
            if (showFeatured && featured != null) item("hdr_featured") {
                FeaturedHero(featured, onPlay = { onPlay(featured, false) }, onMv = { onPlay(featured, true) })
            }
            item("car_recent_simple") { CarouselRow("أحدث الفيديوهات", videos.take(10), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
        HomeKind.DECK -> {
            item("hdr_deck") { MiniTurntableDeck(current, isPlaying, progress, onTogglePlay, onOpenCurrent) }
        }
        HomeKind.POSTERS -> {
            if (showFeatured && featured != null) item("hdr_featured") {
                FeaturedHero(featured, onPlay = { onPlay(featured, false) }, onMv = { onPlay(featured, true) })
            }
            val continueWatching = recent.filter { it.isVideo }
            item("car_continue") { CarouselRow("متابعة المشاهدة", continueWatching, selectedKeys, true, { onPlay(it, false) }, onLongPress) }
            item("car_recent") { CarouselRow("أحدث الأفلام والفيديوهات", videos.take(14), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
            item("car_most") { CarouselRow("الأكثر تشغيلاً 🔥", mostPlayed, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
            item("car_music") { CarouselRow("موسيقى", music.take(14), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
        HomeKind.EDITORIAL -> {
            item("hdr_editorial") { EditorialHeader(visible.size) }
            if (showFeatured && featured != null) item("hdr_featured") {
                FeaturedHero(featured, onPlay = { onPlay(featured, false) }, onMv = { onPlay(featured, true) })
            }
            item("car_top") { CarouselRow("أفضل الاختيارات لك", (if (mostPlayed.isNotEmpty()) mostPlayed else music).take(12), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
            item("car_recent_n") { CarouselRow("شُغّل مؤخراً", recent, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
        HomeKind.STACK_HERO -> {
            if (showFeatured && featured != null) item("hdr_stack") {
                StackedHero(featured, onPlay = { onPlay(featured, false) }, rotated = true)
            }
            item("car_recent_c") { CarouselRow("أحدث الفيديوهات", videos.take(10), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
            item("car_most_c") { CarouselRow("الأكثر تشغيلاً 🔥", mostPlayed, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
        HomeKind.FRAMED -> {
            if (showFeatured && featured != null) item("hdr_framed") {
                FramedHero(featured, onPlay = { onPlay(featured, false) }, onMv = { onPlay(featured, true) })
            }
            item("car_gold_recent") { CarouselRow("◆ شُغّل مؤخراً", recent, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
            item("car_gold_videos") { CarouselRow("◆ أحدث الفيديوهات", videos.take(10), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
        HomeKind.STATS -> {
            item("hdr_stats") { StatsRow(visible.size, videos.size, music.size) }
            if (showFeatured && featured != null) item("hdr_stack_e") {
                StackedHero(featured, onPlay = { onPlay(featured, false) }, rotated = false)
            }
            item("car_em_recent") { CarouselRow("شُغّل مؤخراً", recent, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
            item("car_em_videos") { CarouselRow("أحدث الفيديوهات", videos.take(10), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
        HomeKind.RING -> {
            if (showFeatured && featured != null) item("hdr_ring") {
                RingHero(featured, if (current != null) progress else 0f, isPlaying && current != null,
                    onPlay = { onPlay(featured, false) }, onToggle = { if (current != null) onTogglePlay() else onPlay(featured, false) })
            }
            item("car_ring_recent") { CarouselRow("شُغّل مؤخراً", recent, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
            item("car_ring_music") { CarouselRow("موسيقى", music.take(12), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
        HomeKind.RECENTS -> {
            item("car_am_recent") { CarouselRow("شُغّل مؤخراً", recent, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
            if (showFeatured && featured != null) item("hdr_featured") {
                FeaturedHero(featured, onPlay = { onPlay(featured, false) }, onMv = { onPlay(featured, true) })
            }
            item("car_am_most") { CarouselRow("الأكثر تشغيلاً 🔥", mostPlayed, selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
        HomeKind.HERO_ROW -> {
            if (showFeatured && featured != null) item("hdr_featured") {
                FeaturedHero(featured, onPlay = { onPlay(featured, false) }, onMv = { onPlay(featured, true) })
            }
            item("car_recent_simple") { CarouselRow("أحدث الفيديوهات", videos.take(10), selectedKeys, false, { onPlay(it, false) }, onLongPress) }
        }
    }
}
