package com.rtedtt.spiderplay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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

/**
 * محرك الثيمات المعماري:
 * مجهز لاستضافة ثيمات كاملة تغير شكل وترتيب التطبيق بالكامل في التحديثات القادمة
 */
enum class SpiderLayoutTheme(val title: String, val badge: String) {
    VISION_GLASS("زجاجي visionOS", "مفعّل"),
    CYBER_DECK("سطح سايبربانك", "قريباً"),
    CLASSIC_VINYL("استوديو كلاسيك", "قريباً"),
    CINEMA_DARK("سينما داكنة", "قريباً")
}

data class DynamicArtworkPalette(
    val primaryGlow: Color,
    val secondaryGlow: Color
)

fun paletteForItem(item: MediaItemModel?): DynamicArtworkPalette {
    if (item == null) {
        return DynamicArtworkPalette(SpiderCrimson, SpiderCyan)
    }
    val palettes = listOf(
        DynamicArtworkPalette(Color(0xFFE63946), Color(0xFFFF7B00)), // ناري أحمر وبرتقالي
        DynamicArtworkPalette(Color(0xFF38BDF8), Color(0xFF818CF8)), // سماوي وبنفسجي
        DynamicArtworkPalette(Color(0xFF10B981), Color(0xFF06B6D4)), // زمردي وفيروزي
        DynamicArtworkPalette(Color(0xFFF43F5E), Color(0xFFD946EF)), // وردي ونيون
        DynamicArtworkPalette(Color(0xFFF59E0B), Color(0xFFEF4444))  // ذهبي وقرمزي
    )
    val idx = abs((item.title.hashCode() + item.id.toInt())) % palettes.size
    return palettes[idx]
}

@Composable
fun GlassAmbientBackground(
    accentPrimary: Color = SpiderCrimson,
    accentSecondary: Color = SpiderCyan,
    content: @Composable BoxScope.() -> Unit
) {
    val animPrimary by animateColorAsState(
        targetValue = accentPrimary,
        animationSpec = tween(700),
        label = "primaryGlow"
    )
    val animSecondary by animateColorAsState(
        targetValue = accentSecondary,
        animationSpec = tween(700),
        label = "secondaryGlow"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF151822),
                        Color(0xFF0E1118),
                        Color(0xFF080A0E)
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(animPrimary.copy(alpha = 0.25f), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.14f),
                    radius = size.width * 0.72f
                ),
                radius = size.width * 0.72f,
                center = Offset(size.width * 0.85f, size.height * 0.14f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(animSecondary.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(size.width * 0.15f, size.height * 0.58f),
                    radius = size.width * 0.75f
                ),
                radius = size.width * 0.75f,
                center = Offset(size.width * 0.15f, size.height * 0.58f)
            )
        }
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    fillAlpha: Float = 0.10f,
    solidBackdrop: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.36f),
            Color.White.copy(alpha = 0.08f),
            Color.White.copy(alpha = 0.20f)
        )
    )
    val baseAlpha = if (solidBackdrop) 0.94f else 0.76f
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF232838).copy(alpha = (fillAlpha + 0.68f).coerceAtMost(0.96f)),
                        Color(0xFF141720).copy(alpha = baseAlpha)
                    )
                )
            )
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                } else Modifier
            ),
        content = content
    )
}

@Composable
fun GlassCategoryPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val bgColor = if (selected) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.09f)
    val textColor = if (selected) Color(0xFF111318) else Color.White.copy(alpha = 0.88f)
    val borderColor = if (selected) Color.White else Color.White.copy(alpha = 0.18f)

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.height(50.dp),
        cornerRadius = 25.dp,
        fillAlpha = 0.08f
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "بحث",
                tint = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(20.dp)
            )
            TextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = "ابحث عن فيديو أو أغنية...",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 13.sp
                    )
                },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = SpiderCrimson
                ),
                modifier = Modifier.weight(1f)
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "مسح",
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerBottomSheet(
    bandLevels: List<Float>,
    onBandChange: (Int, Float) -> Unit,
    onPresetSelect: (String) -> Unit,
    loudnessGain: Float,
    onLoudnessChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF151822),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("معادل الصوت ومضخم البيز", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = SpiderCrimson)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("عادي", "بيز قوي", "بوب", "هيب هوب", "صافي").forEach { preset ->
                    GlassCategoryPill(
                        label = preset,
                        selected = false,
                        onClick = { onPresetSelect(preset) }
                    )
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("مضخم الصوت الفائق (Volume Boost)", fontSize = 13.sp, color = SpiderCyan)
                    Text("${100 + (loudnessGain * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = loudnessGain,
                    onValueChange = onLoudnessChange,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = SpiderCyan
                    )
                )
            }

            val freqLabels = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
            bandLevels.forEachIndexed { idx, level ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = freqLabels.getOrElse(idx) { "B${idx + 1}" },
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.width(48.dp)
                    )
                    Slider(
                        value = level,
                        onValueChange = { onBandChange(idx, it) },
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = SpiderCrimson
                        )
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun SleepTimerDialog(
    remainingMinutes: Int?,
    onSelectMinutes: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF181C28),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Text(
                text = if (remainingMinutes != null) "مؤقت النوم (متبقي $remainingMinutes د)" else "مؤقت النوم الذكي",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 45, 60).forEach { mins ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 14.dp,
                        onClick = {
                            onSelectMinutes(mins)
                            onDismiss()
                        }
                    ) {
                        Text(
                            text = "إيقاف تلقائي بعد $mins دقيقة",
                            color = Color.White,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                if (remainingMinutes != null) {
                    TextButton(
                        onClick = {
                            onSelectMinutes(null)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("إلغاء المؤقت الحالي", color = SpiderCrimson, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق", color = SpiderCyan)
            }
        }
    )
}

@Composable
fun PinVaultDialog(
    existingPin: String?,
    onPinSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF181C28),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Text(
                text = if (existingPin == null) "إنشاء رقم سري للخزنة (4 أرقام)" else "أدخل الرقم السري للخزنة 🔒",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) input = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    placeholder = { Text("****", color = Color.White.copy(alpha = 0.4f)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = SpiderCrimson
                    )
                )
                if (errorMsg != null) {
                    Text(errorMsg ?: "", color = SpiderCrimson, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (input.length != 4) {
                        errorMsg = "أدخل 4 أرقام بالضبط"
                    } else if (existingPin == null) {
                        onPinSuccess(input)
                    } else if (input == existingPin) {
                        onPinSuccess(input)
                    } else {
                        errorMsg = "الرقم السري غير صحيح!"
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = SpiderCrimson)
            ) {
                Text(if (existingPin == null) "حفظ وفتح" else "دخول", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = Color.White.copy(alpha = 0.7f))
            }
        }
    )
}
