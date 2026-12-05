package com.rtedtt.spiderplay

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ───────────────────────── العلامات (Scene Bookmarks) ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    bookmarks: List<Bookmark>,
    currentPos: Long,
    onAdd: (String) -> Unit,
    onJump: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onDismiss: () -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    val primary = LocalSpider.current.primary
    if (adding) {
        TextInputDialog("علامة جديدة عند ${formatDuration(currentPos)}", "مشهد ${formatDuration(currentPos)}", "اسم العلامة", "حفظ",
            onConfirm = { onAdd(it); adding = false }, onDismiss = { adding = false })
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF151822), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("🔖 علامات المشاهد", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Button(onClick = { adding = true }, colors = ButtonDefaults.buttonColors(containerColor = primary)) { Text("＋ هنا", color = Color.White) }
            }
            if (bookmarks.isEmpty()) Text("لا توجد علامات — اضغط «＋ هنا» لحفظ هذه اللحظة.", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                bookmarks.forEach { b ->
                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 14.dp, onClick = { onJump(b) }) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(formatDuration(b.posMs), color = SpiderCyan, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(12.dp))
                            Text(b.name, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { onDelete(b) }) { Icon(Icons.Rounded.Delete, "حذف", tint = Color(0xFFFF6B6B)) }
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── مسارات الصوت والترجمة المضمنة ─────────────────────────

@Composable
fun TrackSelectorDialog(exoPlayer: ExoPlayer, tracks: Tracks, onDismiss: () -> Unit) {
    val primary = LocalSpider.current.primary
    fun label(g: Tracks.Group, i: Int): String {
        val f = g.getTrackFormat(i)
        val lang = f.language?.takeIf { it != "und" }?.let { java.util.Locale(it).displayLanguage }
        val extra = if (g.type == C.TRACK_TYPE_AUDIO && f.channelCount > 0) " • ${f.channelCount}ch" else ""
        return (f.label ?: lang ?: "مسار ${i + 1}") + extra
    }
    val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
    val text = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
    val textDisabled = exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28), titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text("🎞 مسارات الصوت والترجمة", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("الصوت", color = primary, fontWeight = FontWeight.Bold)
                if (audio.isEmpty()) Text("لا توجد مسارات صوت متعددة", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                audio.forEach { g ->
                    for (i in 0 until g.length) {
                        val sel = g.isTrackSelected(i)
                        TrackRow(label(g, i), sel) {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                            onDismiss()
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("الترجمة المضمنة", color = primary, fontWeight = FontWeight.Bold)
                TrackRow("بدون ترجمة", textDisabled || text.none { g -> (0 until g.length).any { g.isTrackSelected(it) } }) {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                    onDismiss()
                }
                text.forEach { g ->
                    for (i in 0 until g.length) {
                        TrackRow(label(g, i), g.isTrackSelected(i) && !textDisabled) {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                            onDismiss()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = SpiderCyan) } }
    )
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val primary = LocalSpider.current.primary
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .background(if (selected) primary.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f))
            .clickable { onClick() }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, modifier = Modifier.weight(1f), fontSize = 13.sp)
        if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = primary, modifier = Modifier.size(18.dp))
    }
}

// ───────────────────────── تنسيق الترجمة ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleStyleSheet(
    size: Int, colorIdx: Int, bgPct: Int, delayMs: Long,
    onSize: (Int) -> Unit, onColor: (Int) -> Unit, onBg: (Int) -> Unit, onDelay: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val primary = LocalSpider.current.primary
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF151822), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("🔤 تنسيق الترجمة", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("حجم الخط: $size", fontSize = 13.sp)
            Slider(size.toFloat(), { onSize(it.toInt()) }, valueRange = 12f..40f, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = primary))
            Text("اللون", fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SubtitleColors.forEachIndexed { i, c ->
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(c)
                            .then(if (i == colorIdx) Modifier.background(Color.Transparent) else Modifier)
                            .clickable { onColor(i) },
                        contentAlignment = Alignment.Center
                    ) { if (i == colorIdx) Icon(Icons.Rounded.Check, null, tint = Color.Black) }
                }
            }
            Text("شفافية الخلفية: $bgPct%", fontSize = 13.sp)
            Slider(bgPct.toFloat(), { onBg(it.toInt()) }, valueRange = 0f..100f, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = primary))
            Text("مزامنة التوقيت: ${"%+.1f".format(delayMs / 1000f)} ثانية (للترجمة الخارجية)", fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onDelay(delayMs - 500L) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2F3F))) { Text("−0.5s", color = Color.White) }
                Button(onClick = { onDelay(0L) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2F3F))) { Text("صفر", color = Color.White) }
                Button(onClick = { onDelay(delayMs + 500L) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2F3F))) { Text("+0.5s", color = Color.White) }
            }
        }
    }
}

// ───────────────────────── قائمة "التالي" التفاعلية ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(exoPlayer: ExoPlayer, onSaveAsPlaylist: (String) -> Unit = {}, onDismiss: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(exoPlayer) {
        val l = object : Player.Listener {
            override fun onTimelineChanged(t: androidx.media3.common.Timeline, reason: Int) { version++ }
            override fun onMediaItemTransition(m: androidx.media3.common.MediaItem?, reason: Int) { version++ }
        }
        exoPlayer.addListener(l)
        onDispose { exoPlayer.removeListener(l) }
    }
    val count = exoPlayer.mediaItemCount
    val current = exoPlayer.currentMediaItemIndex
    val titles = remember(version, count) {
        val seen = HashMap<String, Int>()
        List(count) { i ->
            val item = exoPlayer.getMediaItemAt(i)
            val md = item.mediaMetadata
            val n = (seen[item.mediaId] ?: 0)
            seen[item.mediaId] = n + 1
            Triple(md.title?.toString() ?: "—", md.artist?.toString() ?: "", item.mediaId + "#" + n)   // مفتاح ثابت وفريد حتى مع التكرار
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { if (current in 0 until count) listState.scrollToItem(current) }
    val primary = LocalSpider.current.primary

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF151822), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 16.dp)) {
            var saveName by remember { mutableStateOf("") }
            Text("📜 التالي في القائمة ($count)", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(6.dp))
            Text("اسحب ☰ لإعادة الترتيب • اضغط على عنصر لتشغيله", fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(horizontal = 6.dp))
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = saveName, onValueChange = { saveName = it.take(30) }, label = { Text("اسم قائمة جديدة") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { if (saveName.isNotBlank()) { onSaveAsPlaylist(saveName); saveName = "" } }, colors = ButtonDefaults.buttonColors(containerColor = primary)) { Text("حفظ", color = Color.White) }
            }
            LazyColumn(Modifier.heightIn(max = 520.dp), state = listState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(titles, key = { _, t -> t.third }) { i, t ->
                    val isCur = i == current
                    Row(
                        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .background(if (isCur) primary.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f))
                            .clickable { exoPlayer.seekTo(i, 0L); exoPlayer.play() }
                            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isCur) Icon(Icons.Rounded.GraphicEq, null, tint = primary, modifier = Modifier.size(18.dp))
                        else Text("${i + 1}", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.width(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.first, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.second.isNotBlank()) Text(t.second, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, maxLines = 1)
                        }
                        val rowIdx by rememberUpdatedState(i)
                        Box(
                            Modifier.size(44.dp).pointerInput(Unit) {
                                var acc = 0f
                                val step = 56.dp.toPx()
                                detectDragGestures(onDragStart = { acc = 0f }) { change, drag ->
                                    change.consume()
                                    acc += drag.y
                                    if (acc > step && rowIdx < exoPlayer.mediaItemCount - 1) { exoPlayer.moveMediaItem(rowIdx, rowIdx + 1); acc -= step }
                                    else if (acc < -step && rowIdx > 0) { exoPlayer.moveMediaItem(rowIdx, rowIdx - 1); acc += step }
                                }
                            },
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Rounded.DragHandle, "سحب", tint = Color.White.copy(alpha = 0.6f)) }
                        IconButton(onClick = { if (i > 0) exoPlayer.moveMediaItem(i, i - 1) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "أعلى", tint = Color.White.copy(alpha = if (i > 0) 0.85f else 0.25f))
                        }
                        IconButton(onClick = { if (i < count - 1) exoPlayer.moveMediaItem(i, i + 1) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.KeyboardArrowDown, "أسفل", tint = Color.White.copy(alpha = if (i < count - 1) 0.85f else 0.25f))
                        }
                        IconButton(onClick = { if (count > 1) exoPlayer.removeMediaItem(i) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Close, "إزالة", tint = Color(0xFFFF6B6B))
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── قاطع النغمات ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrimDialog(
    item: MediaItemModel,
    exoPlayer: ExoPlayer,
    onSetRingtone: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val total = item.durationMs.coerceAtLeast(1000L).toFloat()
    var range by remember { mutableStateOf(0f..minOf(total, 30_000f)) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var resultUri by remember { mutableStateOf<Uri?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val primary = LocalSpider.current.primary

    AlertDialog(
        onDismissRequest = { if (progress == null) onDismiss() },
        containerColor = Color(0xFF181C28), titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text("✂️ قاطع النغمات", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.title, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                RangeSlider(
                    value = range, onValueChange = { range = it }, valueRange = 0f..total,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = primary)
                )
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("من ${formatDuration(range.start.toLong())}", fontSize = 12.sp, color = SpiderCyan)
                    Text("المدة ${formatDuration((range.endInclusive - range.start).toLong())}", fontSize = 12.sp)
                    Text("إلى ${formatDuration(range.endInclusive.toLong())}", fontSize = 12.sp, color = SpiderCyan)
                }
                TextButton(onClick = { exoPlayer.seekTo(range.start.toLong()); exoPlayer.play() }) { Text("▶ معاينة من البداية", color = primary) }
                progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth(), color = primary) }
                error?.let { Text("⚠️ $it", color = Color(0xFFFF6B6B), fontSize = 12.sp) }
                resultUri?.let {
                    Text("✅ تم الحفظ في Music/SpiderPlay_Ringtones", color = Color(0xFF7CFFB2), fontSize = 12.sp)
                    Button(onClick = { onSetRingtone(it) }, colors = ButtonDefaults.buttonColors(containerColor = primary)) { Text("🔔 تعيين كنغمة رنين", color = Color.White) }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = progress == null,
                onClick = {
                    error = null; resultUri = null; progress = 0f
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            extractAudioRange(
                                context, item.uri, (range.start * 1000).toLong(), (range.endInclusive * 1000).toLong(),
                                item.title, "SpiderPlay_Ringtones", true
                            ) { p -> progress = p }
                        }
                        progress = null
                        r.onSuccess { resultUri = it }.onFailure { error = it.message ?: "فشل القص" }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = primary)
            ) { Text("قص وحفظ", color = Color.White) }
        },
        dismissButton = { TextButton(onClick = { if (progress == null) onDismiss() }) { Text("إغلاق", color = Color.White.copy(alpha = 0.7f)) } }
    )
}

@Composable
fun ProgressDialog(title: String, progress: Float?) {
    AlertDialog(
        onDismissRequest = {}, containerColor = Color(0xFF181C28), titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = LocalSpider.current.primary)
                else {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = LocalSpider.current.primary)
                    Text("${(progress * 100).toInt()}%", fontSize = 12.sp)
                }
            }
        },
        confirmButton = {}
    )
}

// ───────────────────────── محرر الوسوم والغلاف ─────────────────────────

@Composable
fun TagEditorDialog(
    item: MediaItemModel,
    onSave: (String, String, Uri?) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(item.title) }
    var artist by remember { mutableStateOf(item.subtitle) }
    var cover by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) cover = it }
    val primary = LocalSpider.current.primary
    val fieldColors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = primary)
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28), titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text("🏷 تعديل الوسوم والغلاف", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, singleLine = true, label = { Text("العنوان") }, colors = fieldColors)
                OutlinedTextField(artist, { artist = it }, singleLine = true, label = { Text("الفنان") }, colors = fieldColors)
                OutlinedButton(onClick = { picker.launch("image/*") }) {
                    Icon(Icons.Rounded.Image, null, tint = primary)
                    Spacer(Modifier.width(6.dp))
                    Text(if (cover != null) "تم اختيار غلاف جديد ✓" else "اختيار غلاف من المعرض", color = Color.White)
                }
                Text("التعديلات تُحفظ داخل قاعدة بيانات SpiderPlay فقط ولا تغيّر الملف الأصلي.", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title.trim().ifEmpty { item.title }, artist.trim(), cover) }, colors = ButtonDefaults.buttonColors(containerColor = primary)) { Text("حفظ", color = Color.White) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onReset) { Text("استرجاع الأصلي", color = Color(0xFFFF6B6B)) }
                TextButton(onClick = onDismiss) { Text("إلغاء", color = Color.White.copy(alpha = 0.7f)) }
            }
        }
    )
}

// ───────────────────────── فاحص الميديا ─────────────────────────

@Composable
fun InspectorDialog(rows: List<Pair<String, String>>?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28), titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text("ℹ️ معلومات الميديا والكودك", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            if (rows == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = LocalSpider.current.primary)
            else Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { (k, v) ->
                    Column {
                        Text(k, color = SpiderCyan, fontSize = 11.sp)
                        Text(v, color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = SpiderCyan) } }
    )
}

// ───────────────────────── منظف التكرار والملفات الكبيرة ─────────────────────────

@Composable
fun CleanerDialog(
    result: CleanerResult?,
    onDelete: (List<MediaItemModel>) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember(result) {
        mutableStateOf(result?.duplicates?.flatMap { g -> g.drop(1).map { it.uniqueKey } }?.toSet() ?: emptySet())
    }
    val primary = LocalSpider.current.primary
    val all = remember(result) { (result?.duplicates?.flatten().orEmpty() + result?.large.orEmpty()).associateBy { it.uniqueKey } }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28), titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text("🧹 منظف التخزين", fontWeight = FontWeight.Bold) },
        text = {
            if (result == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator(color = primary)
                    Text("جاري الفحص...", modifier = Modifier.padding(top = 8.dp))
                }
            } else Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassCategoryPill("المكررات (${result.duplicates.size})", tab == 0) { tab = 0 }
                    GlassCategoryPill("أكبر من 500MB (${result.large.size})", tab == 1) { tab = 1 }
                }
                Spacer(Modifier.height(8.dp))
                val rows: List<MediaItemModel> = if (tab == 0) result.duplicates.flatten() else result.large
                if (rows.isEmpty()) Text("لا يوجد شيء للتنظيف ✨", color = Color.White.copy(alpha = 0.7f))
                LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(rows, key = { _, m -> "cl_${tab}_${m.uniqueKey}" }) { _, m ->
                        val on = selected.contains(m.uniqueKey)
                        Row(
                            Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .clickable { selected = if (on) selected - m.uniqueKey else selected + m.uniqueKey }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(on, { selected = if (it) selected + m.uniqueKey else selected - m.uniqueKey }, colors = CheckboxDefaults.colors(checkedColor = primary))
                            Column(Modifier.weight(1f)) {
                                Text(m.title, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${formatSize(m.sizeBytes)} • ${m.folderName}", color = Color.White.copy(alpha = 0.55f), fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selected.isNotEmpty(),
                onClick = { onDelete(selected.mapNotNull { all[it] }) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
            ) { Text("حذف المحدد (${selected.size})", color = Color.White) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = Color.White.copy(alpha = 0.7f)) } }
    )
}
