package com.rtedtt.spiderplay

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign


private fun hoursText(ms: Long): String {
    val h = ms / 3_600_000L
    val m = (ms / 60_000L) % 60
    return if (h > 0) "${h}س ${m}د" else "${m}د"
}

@Composable
private fun SettingsCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable ColumnScope.() -> Unit) {
    val s = LocalSpider.current
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 22.dp, fillAlpha = 0.18f) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(s.primary.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = s.primary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            content()
        }
    }
}

@Composable
private fun SwitchLine(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LabelLine(t: String) = Text(t, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun ToolTile(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val s = LocalSpider.current
    Box(
        modifier.height(54.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, s.primary.copy(alpha = 0.25f), RoundedCornerShape(14.dp)).themedPress { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
}

/**
 * شاشة الإعدادات الكاملة المستقلة (بدل الـ Bottom Sheet): ملخص سريع + 4 بطاقات منظمة.
 * تُفتح من AppOverlays داخل AnimatedVisibility (slideInHorizontally + fadeIn).
 */
@Composable
fun SettingsScreen(ui: SettingsUi, cb: SettingsCallbacks, onDismiss: () -> Unit) {
    val s = LocalSpider.current
    val primary = ui.accent.primary
    ThemedBackground(s.primary, s.secondary) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.ArrowForward, "رجوع", tint = Color.White) }
                Text("الإعدادات", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // ملخص سريع
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(
                        Triple(Icons.Rounded.Headphones, hoursText(ui.listenMs), "وقت الاستماع"),
                        Triple(Icons.Rounded.PlayCircle, "${ui.totalPlays}", "مرات التشغيل"),
                        Triple(Icons.Rounded.Storage, "${ui.cacheMb}MB", "الكاش")
                    ).forEach { (ic, value, label) ->
                        GlassCard(Modifier.weight(1f), cornerRadius = 18.dp, fillAlpha = 0.2f) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(ic, null, tint = primary, modifier = Modifier.size(22.dp))
                                Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
                            }
                        }
                    }
                }

                // 1) المظهر والثيمات
                SettingsCard("المظهر والثيمات", Icons.Rounded.Palette) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(SpiderLayoutTheme.entries.toList()) { t ->
                            val sel = t == ui.theme
                            val tp = t.fixedPrimary ?: primary
                            val ts = t.fixedSecondary ?: ui.accent.secondary
                            Column(
                                Modifier.width(112.dp).clip(RoundedCornerShape(16.dp))
                                    .background(if (sel) tp.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) tp else Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                                    .themedPress(sel) { cb.onTheme(t) }.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(10.dp))
                                        .background(Brush.verticalGradient(listOf(t.bgTop, t.bgMid, t.bgBottom)))
                                ) {
                                    Box(
                                        Modifier.align(Alignment.Center).offset(y = (-6).dp).size(width = 70.dp, height = 24.dp)
                                            .clip(themeShape(t, 7.dp)).background(Brush.verticalGradient(listOf(t.cardTop, t.cardBottom)))
                                            .border(1.dp, t.borderA, themeShape(t, 7.dp))
                                    )
                                    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(Modifier.size(8.dp).clip(CircleShape).background(tp))
                                        Box(Modifier.size(8.dp).clip(CircleShape).background(ts))
                                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.7f)))
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text("${t.emoji} ${t.title}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center, minLines = 2)
                            }
                        }
                    }
                    LabelLine("لون التمييز (Glass Accent)")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentOption.entries.forEach { a ->
                            Box(
                                Modifier.size(38.dp).clip(CircleShape).background(Brush.linearGradient(listOf(a.primary, a.secondary)))
                                    .border(if (a == ui.accent) 3.dp else 1.dp, if (a == ui.accent) Color.White else Color.White.copy(alpha = 0.25f), CircleShape)
                                    .themedPress(a == ui.accent) { cb.onAccent(a) }
                            )
                        }
                    }
                    SwitchLine("تطبيق لون التمييز على كل الثيمات", "يصبغ الأزرار والتوهج حتى في الثيمات ذات الألوان الثابتة", ui.accentAll, cb.onAccentAll)
                    SwitchLine("وضع AMOLED الأسود النقي", "#000000 وبلا توهج أو أنيميشن لتوفير البطارية", ui.amoled, cb.onAmoled)
                }

                // 2) المشغل والصوت
                SettingsCard("المشغل والصوت", Icons.Rounded.GraphicEq) {
                    LabelLine("مدة القفز بالنقر المزدوج")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 30).forEach { v -> GlassCategoryPill("${v}s", ui.doubleTapSec == v) { cb.onDoubleTapSec(v) } }
                    }
                    LabelLine("إخفاء أشرطة الفيديو تلقائياً")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "لا تختفي", 3 to "3 ث", 4 to "4 ث", 6 to "6 ث", 10 to "10 ث").forEach { (v, l) -> GlassCategoryPill(l, ui.controlsHideSec == v) { cb.onControlsHide(v) } }
                    }
                    LabelLine("أزرار شريط الفيديو السفلي (اختر 4)")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("rotate" to "تدوير", "lock" to "قفل", "speed" to "سرعة", "audio" to "كموسيقى", "mv" to "MV", "night" to "ليلي", "mirror" to "قلب", "aspect" to "أبعاد", "pip" to "نافذة", "shot" to "لقطة").forEach { (id, label) ->
                            val on = ui.barButtons.contains(id)
                            GlassCategoryPill(label, on) {
                                val next = if (on) ui.barButtons - id else if (ui.barButtons.size < 4) ui.barButtons + id else ui.barButtons
                                if (next.isNotEmpty()) cb.onBarButtons(next)
                            }
                        }
                    }
                    LabelLine("التلاشي بين الأغاني (Crossfade)")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 2, 4, 6, 8, 10).forEach { v -> GlassCategoryPill(if (v == 0) "بدون" else "${v}ث", ui.crossfadeSec == v) { cb.onCrossfade(v) } }
                    }
                    SwitchLine("فتح صفحة الاستماع فوراً", "عند تشغيل أي أغنية من المكتبة أو الأونلاين", ui.autoOpen, cb.onAutoOpen)
                    SwitchLine("مُسوّي مستوى الصوت (ReplayGain)", "يخفّض المقاطع الأعلى صوتاً حسب وسم REPLAYGAIN", ui.replayGain, cb.onReplayGain)
                    SwitchLine("تخطي الصمت (Skip Silence)", null, ui.skipSilence, cb.onSkipSilence)
                    SwitchLine("الهز للتالي", null, ui.shake, cb.onShake)
                    SwitchLine("اهتزاز لمسي", null, ui.haptics, cb.onHaptics)
                }

                // 3) الأونلاين والتنزيلات
                SettingsCard("الأونلاين والتنزيلات", Icons.Rounded.Cloud) {
                    LabelLine("الجودة الافتراضية للبث والتحميل")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StreamQuality.entries.forEachIndexed { i, q -> GlassCategoryPill(q.label, ui.streamQuality == i) { cb.onStreamQuality(i) } }
                    }
                    SwitchLine("التحميل عبر Wi-Fi فقط", "يمنع التحميل على بيانات الهاتف", ui.wifiOnly, cb.onWifiOnly)
                    Text("مسار التنزيل: الصوت → Music/SpiderPlay  •  الفيديو → Movies/SpiderPlay", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("الكاش المؤقت: ${ui.cacheMb} MB / 150 MB", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                        GlassCategoryPill("مسح الكاش", false) { cb.onClearCache() }
                    }
                }

                Text("SpiderPlay v7.0", color = Color.White.copy(alpha = 0.35f), fontSize = 11.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                // 4) الأدوات والخصوصية
                SettingsCard("الأدوات والخصوصية", Icons.Rounded.Security) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ToolTile("🚗 وضع القيادة", Modifier.weight(1f)) { onDismiss(); cb.onDriveMode() }
                        ToolTile("🧹 منظف التخزين", Modifier.weight(1f)) { onDismiss(); cb.onCleaner() }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ToolTile("🔎 مسح عميق", Modifier.weight(1f)) { onDismiss(); cb.onDeepScan() }
                        ToolTile("🔓 صلاحية كل الملفات", Modifier.weight(1f)) { cb.onGrantAllFiles() }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ToolTile("💾 نسخ احتياطي", Modifier.weight(1f)) { cb.onBackup() }
                        ToolTile("♻️ استعادة", Modifier.weight(1f)) { cb.onRestore() }
                    }
                    SwitchLine("وضع توفير البطارية", if (ui.saverActive && !ui.saverManual) "مُفعَّل تلقائياً (البطارية ${ui.batteryLevel}%)" else null, ui.saverManual, cb.onSaver)
                    LabelLine("🔒 المجلدات المقفلة بالـ PIN")
                    if (ui.lockedFolders.isEmpty()) Text("اضغط مطوّلاً على أي مجلد ثم «قفل المجلد».", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
                    ui.lockedFolders.forEach { dir ->
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text(dir.substringAfterLast('/').ifBlank { dir }, color = Color.White, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            GlassCategoryPill("فتح القفل 🔓", false) { cb.onUnlockFolder(dir) }
                        }
                    }
                    if (ui.hiddenFolders.isNotEmpty()) {
                        LabelLine("المجلدات المخفية")
                        ui.hiddenFolders.forEach { dir ->
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text(dir.substringAfterLast('/').ifBlank { dir }, color = Color.White, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                GlassCategoryPill("إظهار", false) { cb.onUnhideFolder(dir) }
                            }
                        }
                    }
                    if (ui.topItems.isNotEmpty()) {
                        LabelLine("🏆 الأكثر تشغيلاً")
                        ui.topItems.forEachIndexed { i, line -> Text("${i + 1}. $line", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1) }
                    }
                }
            }
        }
    }
}
