package com.rtedtt.spiderplay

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn

/** تعديل الفنان/الغلاف لعدة ملفات صوتية دفعة واحدة (العنوان يبقى كما هو). */
@Composable
fun BatchTagDialog(count: Int, onApply: (String?, android.net.Uri?) -> Unit, onDismiss: () -> Unit) {
    var artist by remember { mutableStateOf("") }
    var cover by remember { mutableStateOf<android.net.Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { cover = it }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF181C28), titleContentColor = Color.White, textContentColor = Color.White,
        title = { Text("تعديل جماعي ($count ملف)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("اترك الحقل فارغاً للإبقاء على القيمة الحالية.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("اسم الفنان / الألبوم") }, singleLine = true)
                TextButton(onClick = { picker.launch("image/*") }) {
                    Text(if (cover == null) "🖼 اختيار غلاف موحّد" else "✓ تم اختيار الغلاف", color = SpiderCyan)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(artist, cover) }) { Text("تطبيق", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء", color = Color.White.copy(alpha = 0.7f)) } }
    )
}

/** كل النوافذ والحوارات المشتركة — تقرأ حالتها من [vm] فقط. */
@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppOverlays(
    vm: SpiderViewModel,
    theme: SpiderLayoutTheme,
    accent: AccentOption,
    saverActive: Boolean,
    batteryLevel: Int,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onGrantAllFiles: () -> Unit
) {
    with(vm) {
    LaunchedEffect(showSettings) { if (showSettings) refreshCacheSize() }
    // ───── نوافذ مشتركة ─────
    val menuTarget = menuItem
    if (menuTarget != null) {
        val inPl = tab == LibTab.PLAYLISTS && selectedPlaylist != null
        val acts = buildList {
            add(MenuAction("تشغيل بعد الحالي", Icons.Rounded.PlaylistPlay) { playNext(menuTarget) })
            add(MenuAction("إضافة لنهاية القائمة", Icons.Rounded.QueueMusic) { addToQueueEnd(menuTarget) })
            add(MenuAction("إضافة لقائمة تشغيل", Icons.Rounded.PlaylistAdd) { pickerFor = listOf(menuTarget) })
            if (inPl) add(MenuAction("إزالة من هذه القائمة", Icons.Rounded.RemoveCircleOutline) {
                val name = selectedPlaylist!!
                savePlaylists(LinkedHashMap(playlists).also { it[name] = it[name].orEmpty() - menuTarget.uniqueKey })
            })
            add(MenuAction(if (favorites.contains(menuTarget.uniqueKey)) "إزالة من المفضلة" else "إضافة للمفضلة", Icons.Rounded.Favorite) { favorites = prefs.toggleFavorite(menuTarget.uniqueKey) })
            add(MenuAction("تعديل جماعي للوسوم (مع المحدد)", Icons.Rounded.Edit) {
                val sel = (selectedKeys.mapNotNull { byKey[it] } + menuTarget).distinctBy { it.uniqueKey }.filter { !it.isVideo }
                if (sel.size > 1) batchTagItems = sel else toast("حدّد عدة ملفات صوتية أولاً (ضغط مطوّل) ثم اختر هذا الخيار")
            })
            add(MenuAction(if (hiddenKeys.contains(menuTarget.uniqueKey)) "إخراج من الخزنة" else "نقل للخزنة 🔒", Icons.Rounded.Lock) {
                requireVault { hiddenKeys = prefs.toggleHidden(menuTarget.uniqueKey) }
            })
            if (!menuTarget.isVideo) {
                add(MenuAction("تعديل الوسوم والغلاف", Icons.Rounded.Edit) { tagItem = menuTarget })
                add(MenuAction("قص صوتي / نغمة رنين", Icons.Rounded.ContentCut) { trimItem = menuTarget })
                add(MenuAction("تعيين كنغمة رنين", Icons.Rounded.NotificationsActive) { ringtoneFor(menuTarget.uri) })
            } else {
                add(MenuAction("استخراج الصوت (MP3/M4A)", Icons.Rounded.AudioFile) { extractAudio(menuTarget) })
            }
            add(MenuAction("معلومات الملف والكودك", Icons.Rounded.Info) { inspect(menuTarget) })
            add(MenuAction("إعادة تسمية", Icons.Rounded.DriveFileRenameOutline) { renameItem = menuTarget })
            if (menuTarget.parentDir.isNotEmpty()) add(MenuAction("إخفاء هذا المجلد", Icons.Rounded.FolderOff) {
                hiddenFolders = prefs.toggleHiddenFolder(menuTarget.parentDir); toast("تم إخفاء المجلد — يمكن إظهاره من الإعدادات")
            })
            add(MenuAction("حذف", Icons.Rounded.Delete, danger = true) { confirmDelete = listOf(menuTarget) })
        }
        ActionSheet(menuTarget.title, acts) { menuItem = null }
    }
    folderMenu?.let { (name, dir) ->
        ActionSheet("المجلد: $name", listOf(
            MenuAction(if (lockedFolders.contains(dir)) "فتح قفل المجلد 🔓" else "قفل المجلد بالـ PIN 🔒", Icons.Rounded.Lock) {
                if (dir.isNotEmpty()) requireVault {
                    toggleFolderLock(dir)
                    toast(if (lockedFolders.contains(dir)) "تم قفل المجلد 🔒" else "تم فتح قفل المجلد")
                }
            },
            MenuAction("إخفاء المجلد من المكتبة", Icons.Rounded.FolderOff) {
                if (dir.isNotEmpty()) { hiddenFolders = prefs.toggleHiddenFolder(dir); toast("تم الإخفاء — الإظهار من الإعدادات") }
            }
        )) { folderMenu = null }
    }
    pickerFor?.let { items ->
        PlaylistPickerDialog(
            playlists = playlists.keys,
            onPick = { addToPlaylist(it, items); pickerFor = null; clearSelection() },
            onCreate = { name ->
                if (!playlists.containsKey(name)) savePlaylists(LinkedHashMap(playlists).also { it[name] = emptyList() })
                addToPlaylist(name, items); pickerFor = null; clearSelection()
            },
            onDismiss = { pickerFor = null }
        )
    }
    renameItem?.let { it0 ->
        TextInputDialog("إعادة تسمية", it0.fileName.substringBeforeLast('.', it0.title), "الاسم الجديد", "تغيير",
            onConfirm = { requestRename(it0, it); renameItem = null }, onDismiss = { renameItem = null })
    }
    tagItem?.let { t ->
        TagEditorDialog(
            item = t,
            onSave = { title, artist, cover ->
                scope.launch {
                    val coverPath = if (cover != null) copyCoverImage(context, cover, t.uniqueKey) else metaOverrides[t.uniqueKey]?.coverPath
                    val m = MetaOverride(title, artist, coverPath)
                    prefs.setMetaOverride(t.uniqueKey, m)
                    metaOverrides = prefs.getMetaOverrides()
                    if (currentItem?.uniqueKey == t.uniqueKey) {
                        currentItem = currentItem?.copy(title = title, subtitle = artist, customCoverPath = coverPath)
                        PlayerHolder.currentTitle = title; PlayerHolder.currentSubtitle = artist
                    }
                    SpiderWidget.refresh(context)
                    tagItem = null
                }
            },
            onReset = { prefs.setMetaOverride(t.uniqueKey, null); metaOverrides = prefs.getMetaOverrides(); tagItem = null },
            onDismiss = { tagItem = null }
        )
    }
    trimItem?.let { t -> TrimDialog(t, exoPlayer, onSetRingtone = { ringtoneFor(it) }, onDismiss = { trimItem = null }) }
    if (inspectOpen) InspectorDialog(inspectRows) { inspectOpen = false }
    if (cleanerOpen) {
        CleanerDialog(cleanerResult, onDelete = { requestDelete(it) }, onDismiss = { cleanerOpen = false; cleanerResult = null })
    }
    if (showQueue) QueueSheet(exoPlayer, onSaveAsPlaylist = { saveQueueAsPlaylist(it) }) { showQueue = false }
    batchTagItems?.let { items ->
        BatchTagDialog(items.size, onApply = { artist, cover -> applyBatchTags(items, artist, cover) }, onDismiss = { batchTagItems = null })
    }
    if (showEq) {
        EqualizerBottomSheet(
            bandLevels = eqBands,
            onBandChange = { idx, value ->
                eqBands = eqBands.toMutableList().also { if (idx in it.indices) it[idx] = value }
                fx.bands = eqBands; commitFx()
            },
            onPresetSelect = { preset ->
                val vals = when (preset) {
                    "بيز قوي" -> listOf(0.92f, 0.78f, 0.50f, 0.55f, 0.65f)
                    "بوب" -> listOf(0.45f, 0.65f, 0.75f, 0.68f, 0.55f)
                    "هيب هوب" -> listOf(0.88f, 0.72f, 0.48f, 0.60f, 0.75f)
                    "صافي" -> listOf(0.40f, 0.50f, 0.72f, 0.82f, 0.80f)
                    "نقاء الصوت / حوار" -> listOf(0.30f, 0.42f, 0.74f, 0.84f, 0.58f)
                    else -> prefs.getString("eq_preset_$preset", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 5 }
                        ?: listOf(0.5f, 0.5f, 0.5f, 0.5f, 0.5f)
                }
                eqBands = vals
                fx.bands = vals; commitFx()
            },
            loudnessGain = loudnessGain,
            onLoudnessChange = { g -> loudnessGain = g; fx.loudness = g; commitFx() },
            bassLevel = bassLevel,
            onBassChange = { g -> bassLevel = g; fx.bassStrength = g; commitFx() },
            virtLevel = virtLevel,
            onVirtChange = { g -> virtLevel = g; fx.virtStrength = g; commitFx() },
            customPresets = remember(showEq) { (prefs.getString("eq_custom_names", "") ?: "").split("|").filter { it.isNotBlank() } },
            onSavePreset = { name ->
                val names = ((prefs.getString("eq_custom_names", "") ?: "").split("|").filter { it.isNotBlank() } + name).distinct()
                prefs.setString("eq_custom_names", names.joinToString("|"))
                prefs.setString("eq_preset_$name", eqBands.joinToString(","))
            },
            onDeletePreset = { name ->
                val names = (prefs.getString("eq_custom_names", "") ?: "").split("|").filter { it.isNotBlank() && it != name }
                prefs.setString("eq_custom_names", names.joinToString("|"))
            },
            balance = balanceLevel,
            onBalanceChange = { v -> balanceLevel = v; fx.balance = v; commitFx() },
            mono = monoOn,
            onMonoChange = { v -> monoOn = v; fx.mono = v; commitFx() },
            preAmpDb = preAmp,
            onPreAmpChange = { v -> preAmp = v; fx.preAmpDb = v; commitFx() },
            nightMode = nightOn,
            onNightModeChange = { v -> nightOn = v; fx.nightMode = v; commitFx() },
            onTestTone = { playChannelTest() },
            boostDb = fx.estimatedBoostDb(),
            routeLabel = when {
                routeKey.startsWith("bt_") -> "بلوتوث ${routeKey.removePrefix("bt_").replace('_', ' ')}"
                routeKey == "wired" -> "سماعة سلكية"
                else -> "مكبر الهاتف"
            },
            onResetOutput = {
                fx.resetAll()
                pullFx()
                prefs.setString("fx_route_$routeKey", fx.serialize())
                exoPlayer.volume = 1f
                toast("تمت إعادة ضبط مخرج الصوت للوضع النقي")
            },
            onDismiss = { showEq = false }
        )
    }
    if (showSleep) SleepTimerDialog(sleepRemainingMin, { sleepRemainingMin = it }, { showSleep = false })
    if (showVaultPin) {
        PinVaultDialog(
            existingPin = prefs.getVaultPin(),
            onPinSuccess = { pin ->
                if (prefs.getVaultPin() == null) prefs.setVaultPin(pin)
                val k = vaultContinuation
                vaultContinuation = null
                showVaultPin = false
                if (k != null) k() else { isVaultUnlocked = true; tab = LibTab.VAULT }
            },
            onDismiss = { showVaultPin = false; vaultContinuation = null }
        )
    }
    confirmDelete?.let { items ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null }, containerColor = Color(0xFF181C28),
            titleContentColor = Color.White, textContentColor = Color.White,
            title = { Text("حذف نهائي؟", fontWeight = FontWeight.Bold) },
            text = { Text(if (items.size == 1) "سيتم حذف «${items.first().title}» من الجهاز." else "سيتم حذف ${items.size} ملف من الجهاز.") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; requestDelete(items) }) { Text("حذف", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("إلغاء", color = Color.White.copy(alpha = 0.7f)) } }
        )
    }
    if (plCreate) TextInputDialog("قائمة تشغيل جديدة", "", "اسم القائمة", "إنشاء",
        onConfirm = { if (!playlists.containsKey(it)) savePlaylists(LinkedHashMap(playlists).also { m -> m[it] = emptyList() }); plCreate = false },
        onDismiss = { plCreate = false })
    plRename?.let { old ->
        TextInputDialog("إعادة تسمية القائمة", old, "الاسم الجديد", "تغيير",
            onConfirm = { new ->
                val m = LinkedHashMap<String, List<String>>()
                playlists.forEach { (k, v) -> m[if (k == old) new else k] = v }
                savePlaylists(m)
                if (selectedPlaylist == old) selectedPlaylist = new
                plRename = null
            }, onDismiss = { plRename = null })
    }
    plDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { plDelete = null }, containerColor = Color(0xFF181C28), titleContentColor = Color.White, textContentColor = Color.White,
            title = { Text("حذف القائمة «$name»؟", fontWeight = FontWeight.Bold) },
            text = { Text("الملفات نفسها لن تُحذف من الجهاز.") },
            confirmButton = { TextButton(onClick = { savePlaylists(LinkedHashMap(playlists).also { it.remove(name) }); if (selectedPlaylist == name) selectedPlaylist = null; plDelete = null }) { Text("حذف", color = Color(0xFFFF6B6B)) } },
            dismissButton = { TextButton(onClick = { plDelete = null }) { Text("إلغاء", color = Color.White.copy(alpha = 0.7f)) } }
        )
    }
    if (progressTitle != null) ProgressDialog(progressTitle!!, progressValue)

    AnimatedVisibility(
        visible = showSettings,
        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut()
    ) {
        SettingsScreen(
            ui = SettingsUi(
                theme, accent, saverManual, saverActive, hapticsOn, shakeOn, skipSilence, crossfadeSec, listenMs,
                playCounts.values.sum(), hiddenFolders.toList(), allFilesAccessGranted(), batteryLevel,
                controlsHideSec = ctrlHideSec,
                topItems = playCounts.entries.sortedByDescending { it.value }.take(5).mapNotNull { e ->
                    allMedia.firstOrNull { it.uniqueKey == e.key }?.let { "${it.title} — ${e.value}×" }
                },
                accentAll = accentAll,
                amoled = amoledOn, replayGain = replayGainOn, doubleTapSec = doubleTapSec,
                        streamQuality = streamQualityOrd, cacheMb = cacheMb, lockedFolders = lockedFolders.toList(), barButtons = barButtons,
                        wifiOnly = wifiOnly, autoOpen = autoOpenPlayer
            ),
            cb = SettingsCallbacks(
                onTheme = { themeName = it.name; prefs.setThemeName(it.name) },
                onAccent = { accentName = it.name; prefs.setAccentName(it.name) },
                onSaver = { saverManual = it; prefs.setBool("battery_saver", it) },
                onHaptics = { hapticsOn = it; prefs.setBool("haptics", it) },
                onShake = { shakeOn = it; prefs.setBool("shake_skip", it) },
                onSkipSilence = { skipSilence = it; prefs.setBool("skip_silence", it) },
                onCrossfade = { crossfadeSec = it; prefs.setInt("crossfade_sec", it) },
                onUnhideFolder = { hiddenFolders = prefs.toggleHiddenFolder(it) },
                onBackup = onBackup,
                onRestore = onRestore,
                onDeepScan = {
                    progressTitle = "مسح عميق للتخزين..."; progressValue = null
                    scope.launch {
                        val n = deepScanStorage(context)
                        progressTitle = null
                        toast("تم إرسال $n ملف للفهرسة")
                        delay(1500); reloadMedia()
                    }
                },
                onCleaner = {
                    cleanerOpen = true; cleanerResult = null
                    scope.launch { cleanerResult = scanForCleaner(allMedia) }
                },
                onGrantAllFiles = onGrantAllFiles,
                onDriveMode = { showDrive = true },
                onControlsHide = { v -> ctrlHideSec = v; prefs.setInt("ctrl_hide_sec", v) },
                onAccentAll = { v -> accentAll = v; prefs.setInt("accent_all", if (v) 1 else 0) },
                onAmoled = { v -> amoledOn = v; prefs.setInt("amoled", if (v) 1 else 0) },
                onReplayGain = { v -> replayGainOn = v; prefs.setInt("replaygain", if (v) 1 else 0); if (!v) exoPlayer.volume = 1f else applyReplayGain() },
                onDoubleTapSec = { v -> doubleTapSec = v; prefs.setInt("double_tap_sec", v) },
                        onStreamQuality = { setStreamQuality(it) },
                        onClearCache = { clearStreamCache() },
                        onUnlockFolder = { dir -> requireVault { toggleFolderLock(dir); toast("تم فتح قفل المجلد") } },
                        onBarButtons = { updateBarButtons(it) },
                        onWifiOnly = { wifiOnly = it; prefs.setInt("wifi_only", if (it) 1 else 0) },
                        onAutoOpen = { autoOpenPlayer = it; prefs.setInt("auto_open_player", if (it) 1 else 0) }
            ),
            onDismiss = { showSettings = false }
        )
    }
    }
}
