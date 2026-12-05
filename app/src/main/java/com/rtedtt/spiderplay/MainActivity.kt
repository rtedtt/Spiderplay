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
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val vm: SpiderViewModel by viewModels()
    private var pendingShortcut by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShortcut = intent?.getStringExtra("spider_shortcut")
        setContent {
            SpiderPlayRoot(vm, pendingShortcut, onShortcutConsumed = { pendingShortcut = null })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingShortcut = intent.getStringExtra("spider_shortcut")
    }

    override fun onPause() {
        runCatching { vm.persistResume() }
        super.onPause()
    }

    override fun onStop() {
        runCatching { vm.persistResume() }
        super.onStop()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (vm.videoActive) {
            runCatching {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            }
        }
    }
}

data class PendingOp(val kind: Int, val items: List<MediaItemModel>, val newName: String? = null) // 0 rename, 1 delete

fun toExo(m: MediaItemModel): MediaItem = MediaItem.Builder()
    .setUri(m.uri)
    .setMediaId(m.uniqueKey)
    .setMediaMetadata(MediaMetadata.Builder().setTitle(m.title).setArtist(m.subtitle).build())
    .build()

/** الجذر: الصلاحيات ومشغّلات النتائج (SAF) وزر الرجوع وتوجيه الشاشات. */
@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpiderPlayRoot(vm: SpiderViewModel, shortcut: String?, onShortcutConsumed: () -> Unit) {
    val context = LocalContext.current
    val battery by rememberBatteryInfo()
    with(vm) {
        val saverActive = saverManual || amoledOn || (battery.level < 20 && !battery.charging)
        val theme = remember(themeName) { runCatching { SpiderLayoutTheme.valueOf(themeName) }.getOrDefault(SpiderLayoutTheme.VISION_GLASS) }
        val accent = remember(accentName) { runCatching { AccentOption.valueOf(accentName) }.getOrDefault(AccentOption.SPIDER_CRIMSON) }
        val spiderSettings = SpiderSettings(theme, accent, saverActive, hapticsOn, accentAll, amoledOn)

        // ───── الصلاحيات ─────
        val requiredPermissions = remember {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
                Build.VERSION.SDK_INT <= 28 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        LaunchedEffect(Unit) {
            hasPermission = requiredPermissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            hasPermission = grants.values.any { it }
        }
        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        LaunchedEffect(Unit) { if (!hasPermission) permissionLauncher.launch(requiredPermissions) }
        LaunchedEffect(hasPermission) { if (hasPermission) reloadMedia() }

        // ───── مشغّلات النتائج (تحتاج Activity) ─────
        val senderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
            onSenderResult(res.resultCode == android.app.Activity.RESULT_OK)
        }
        val backupCreate = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(prefs.exportJson().toByteArray()) }; true }.getOrDefault(false)
                }
                toast(if (ok) "تم حفظ النسخة الاحتياطية ✓" else "فشل حفظ النسخة")
            }
        }
        val backupOpen = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                val text = readUriText(context, uri)
                if (text != null && prefs.importJson(text)) { reloadFromPrefs(); toast("تمت الاستعادة ✓") } else toast("ملف غير صالح")
            }
        }
        val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) handleVoiceResult(text)
        }
        val allFilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
        fun startVoice(forDrive: Boolean) {
            voiceForDrive = forDrive
            runCatching { voiceLauncher.launch(voiceSearchIntent()) }.onFailure { toast("البحث الصوتي غير متاح على هذا الجهاز") }
        }
        DisposableEffect(Unit) {
            senderHook = { sender -> senderLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
            notifHook = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            openIntentHook = { i -> context.startActivity(i) }
            onDispose { senderHook = {}; notifHook = {}; openIntentHook = {} }
        }

        ShakeEffect(shakeOn && currentItem != null) { playAdjacent(1) }
        HeadsetDisconnectEffect { exoPlayer.pause() }
        LaunchedEffect(shortcut, allMedia.isNotEmpty()) { handleShortcut(shortcut, onShortcutConsumed) }

        // ───── زر الرجوع ─────
        val inTreeSub = tab == LibTab.FOLDERS && treeMode && treeDir != storageRoot()
        val shouldIntercept = showDrive || showVideoOverlay || showFullAudio || selectionMode || inTreeSub ||
            selectedFolder != null || selectedPlaylist != null || tab != LibTab.ALL || searchInput.isNotBlank()
        BackHandler(enabled = shouldIntercept) {
            when {
                showDrive -> showDrive = false
                showVideoOverlay -> { exoPlayer.pause(); showVideoOverlay = false }
                showFullAudio -> showFullAudio = false
                selectionMode -> clearSelection()
                inTreeSub -> treeDir = treeDir.substringBeforeLast('/').ifEmpty { storageRoot() }
                selectedFolder != null -> selectedFolder = null
                selectedPlaylist != null -> selectedPlaylist = null
                searchInput.isNotBlank() -> searchInput = ""
                tab != LibTab.ALL -> { tab = LibTab.ALL; isVaultUnlocked = false }
            }
        }

        // ───── الواجهة ─────
        CompositionLocalProvider(LocalSpider provides spiderSettings) {
            Box(Modifier.fillMaxSize()) {
                val cur = currentItem
            when {
                showDrive -> DriveModeScreen(
                    item = cur, isPlaying = isPlaying, currentPos = currentPos, duration = duration,
                    onTogglePlay = { togglePlay() }, onNext = { playAdjacent(1) }, onPrevious = { playAdjacent(-1) },
                    onVoice = { startVoice(true) }, onClose = { showDrive = false }
                )
                showVideoOverlay && cur != null -> FullScreenVideoPlayer(
                    exoPlayer = exoPlayer, item = cur, prefs = prefs, isPlaying = isPlaying, currentPos = currentPos,
                    duration = duration, speed = playbackSpeed, isFavorite = favorites.contains(cur.uniqueKey),
                    onToggleFavorite = { favorites = prefs.toggleFavorite(cur.uniqueKey) },
                    onSpeedChange = { playbackSpeed = it; exoPlayer.setPlaybackSpeed(it) },
                    onMinimize = { showVideoOverlay = false; showFullAudio = false },
                    onSwitchToAudioOrMv = { mv -> isMvVideoVisible = mv; showVideoOverlay = false; showFullAudio = true },
                    onNext = { playAdjacent(1) }, onPrevious = { playAdjacent(-1) },
                    onShowInfo = { inspect(cur) },
                    onClose = { exoPlayer.pause(); showVideoOverlay = false }
                )
                showFullAudio && cur != null -> FullScreenAudioPlayer(
                    exoPlayer = exoPlayer, item = cur, prefs = prefs, isPlaying = isPlaying, currentPos = currentPos,
                    duration = duration, speed = playbackSpeed, isFavorite = favorites.contains(cur.uniqueKey),
                    isMvVideoVisible = isMvVideoVisible, sleepRemainingMin = sleepRemainingMin,
                    onToggleMvVideo = { isMvVideoVisible = !isMvVideoVisible },
                    onExpandFullVideo = { showFullAudio = false; showVideoOverlay = true },
                    onToggleFavorite = { favorites = prefs.toggleFavorite(cur.uniqueKey) },
                    onOpenEqualizer = { showEq = true }, onOpenSleepTimer = { showSleep = true },
                    onSpeedChange = { playbackSpeed = it; exoPlayer.setPlaybackSpeed(it) },
                    onNext = { playAdjacent(1) }, onPrevious = { playAdjacent(-1) },
                    onOpenQueue = { showQueue = true }, onAddToPlaylist = { pickerFor = listOf(cur) },
                    onEditTags = { tagItem = cur }, onTrim = { trimItem = cur },
                    onDriveMode = { showDrive = true }, onShowInfo = { inspect(cur) },
                    onClose = { showFullAudio = false }
                )
                else -> LibraryScreen(
                    theme = theme, battery = battery, hasPermission = hasPermission, isLoading = isLoading,
                    isRefreshing = isRefreshing, onRefresh = { isRefreshing = true; reloadMedia() },
                    requestPermission = { permissionLauncher.launch(requiredPermissions) },
                    tab = tab, onTab = { t ->
                        if (t == LibTab.VAULT && !isVaultUnlocked) showVaultPin = true
                        else { tab = t; if (t != LibTab.FOLDERS) selectedFolder = null; selectedPlaylist = null }
                    },
                    navSelected = when (tab) { LibTab.ALL -> 0; LibTab.VIDEO -> 1; LibTab.MUSIC -> 2; LibTab.FOLDERS -> 3; else -> -1 },
                    onNav = { i ->
                        when (i) {
                            0 -> tab = LibTab.ALL; 1 -> tab = LibTab.VIDEO; 2 -> tab = LibTab.MUSIC; 3 -> tab = LibTab.FOLDERS
                            else -> showSettings = true
                        }
                        if (i in 0..3) { selectedFolder = null; selectedPlaylist = null }
                    },
                    selectedFolder = selectedFolder, onSelectFolder = { n -> openFolder(n) { nm -> folderGroups.firstOrNull { it.name == nm }?.sampleDir } },
                    treeMode = treeMode, onTreeMode = { treeMode = it; prefs.setBool("tree_view", it) },
                    treeDir = treeDir, onTreeDir = { treeDir = it }, treeListing = treeListing,
                    folderGroups = folderGroups, onFolderLong = { name, dir -> folderMenu = name to dir },
                    searchInput = searchInput, onSearch = { searchInput = it }, onVoice = { startVoice(false) },
                    sortOption = sortOption, onSort = { sortOption = it; prefs.setSortOption(it) },
                    isGridView = isGridView, onGrid = { isGridView = !isGridView; prefs.setGridView(isGridView) },
                    filtered = filteredMedia, visible = visibleMedia, quickFilter = quickFilter, onQuickFilter = { quickFilter = it },
                    lockedFolders = lockedFolders, favorites = favorites, hiddenKeys = hiddenKeys,
                    historyKeys = historyKeys, playCounts = playCounts,
                    playlists = allPlaylists, selectedPlaylist = selectedPlaylist, onSelectPlaylist = { selectedPlaylist = it },
                    onPlaylistNew = { plCreate = true }, onPlaylistRename = { if (isSmartPlaylist(it)) toast("القوائم الذكية تلقائية") else plRename = it }, onPlaylistDelete = { if (isSmartPlaylist(it)) toast("القوائم الذكية تلقائية") else plDelete = it },
                    onPlaylistPlay = { name ->
                        val list = allPlaylists[name].orEmpty().mapNotNull { byKey[it] }
                        if (list.isNotEmpty()) playFrom(list, list.first()) else toast("القائمة فارغة")
                    },
                    selectedKeys = selectedKeys,
                    current = cur, isPlaying = isPlaying, progress = currentPos.toFloat() / duration.coerceAtLeast(1L),
                    onPlay = { m, mv -> playItem(m, mv) },
                    onToggleSelect = { m -> selectedKeys = if (selectedKeys.contains(m.uniqueKey)) selectedKeys - m.uniqueKey else selectedKeys + m.uniqueKey },
                    onToggleFav = { m -> favorites = prefs.toggleFavorite(m.uniqueKey) },
                    onMore = { menuItem = it },
                    onOpenCurrent = { if (cur != null) { if (cur.isVideo && !showFullAudio) showVideoOverlay = true else showFullAudio = true } },
                    onTogglePlay = { togglePlay() }, onNext = { playAdjacent(1) }, onPrevious = { playAdjacent(-1) },
                    onOpenSettings = { showSettings = true },
                    onSelAddPlaylist = { pickerFor = selectedKeys.mapNotNull { byKey[it] } },
                    onSelFavorite = { favorites = prefs.setFavorites(selectedKeys, true); toast("أُضيف للمفضلة"); clearSelection() },
                    onSelVault = { val keys = selectedKeys; requireVault { hiddenKeys = prefs.addHidden(keys); toast("نُقل للخزنة 🔒"); clearSelection() } },
                    onSelDelete = { confirmDelete = selectedKeys.mapNotNull { byKey[it] } },
                    onSelClear = { clearSelection() },
                    onSelExtract = { extractAudioBatch(selectedKeys.mapNotNull { byKey[it] }) },
                    onSelTags = { val sel = selectedKeys.mapNotNull { byKey[it] }.filter { !it.isVideo }; if (sel.isNotEmpty()) batchTagItems = sel else toast("حدّد ملفات صوتية") },
                    pinExists = prefs.getVaultPin() != null
                )
            }

                AppOverlays(
                    vm = vm, theme = theme, accent = accent, saverActive = saverActive, batteryLevel = battery.level,
                    onBackup = { backupCreate.launch("SpiderPlay-backup.json") },
                    onRestore = { backupOpen.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onGrantAllFiles = { allFilesLauncher.launch(allFilesAccessIntent(context)) }
                )
                if (showSplash) GlassSplash { showSplash = false }
            }
        }
    }
}
