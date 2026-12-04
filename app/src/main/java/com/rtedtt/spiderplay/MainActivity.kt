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

class MainActivity : ComponentActivity() {
    companion object {
        /** يُضبط من الواجهة: يحفظ موضع الاستئناف فوراً عند onPause/إطفاء الشاشة. */
        @Volatile var pauseHook: (() -> Unit)? = null
    }

    override fun onPause() {
        runCatching { pauseHook?.invoke() }
        super.onPause()
    }

    override fun onStop() {
        runCatching { pauseHook?.invoke() }
        super.onStop()
    }

    var isVideoActive: Boolean = false
    private var pendingShortcut by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShortcut = intent?.getStringExtra("spider_shortcut")
        setContent {
            SpiderPlayApp(
                shortcut = pendingShortcut,
                onShortcutConsumed = { pendingShortcut = null },
                onVideoStateChanged = { active -> isVideoActive = active }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingShortcut = intent.getStringExtra("spider_shortcut")
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isVideoActive) {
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

@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpiderPlayApp(
    shortcut: String?,
    onShortcutConsumed: () -> Unit,
    onVideoStateChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { SpiderPrefsManager(context) }
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    // ───────── الإعدادات والثيم ─────────
    var themeName by remember { mutableStateOf(prefs.getThemeName()) }
    var accentName by remember { mutableStateOf(prefs.getAccentName()) }
    var saverManual by remember { mutableStateOf(prefs.getBool("battery_saver", false)) }
    var hapticsOn by remember { mutableStateOf(prefs.getBool("haptics", true)) }
    var shakeOn by remember { mutableStateOf(prefs.getBool("shake_skip", false)) }
    var skipSilence by remember { mutableStateOf(prefs.getBool("skip_silence", false)) }
    var crossfadeSec by remember { mutableIntStateOf(prefs.getInt("crossfade_sec", 0)) }
    var treeMode by remember { mutableStateOf(prefs.getBool("tree_view", false)) }
    val battery by rememberBatteryInfo()
    val saverActive = saverManual || (battery.level < 20 && !battery.charging)
    val theme = remember(themeName) { runCatching { SpiderLayoutTheme.valueOf(themeName) }.getOrDefault(SpiderLayoutTheme.VISION_GLASS) }
    val accent = remember(accentName) { runCatching { AccentOption.valueOf(accentName) }.getOrDefault(AccentOption.SPIDER_CRIMSON) }
    var accentAll by remember { mutableStateOf(prefs.getInt("accent_all", 0) == 1) }
    val spiderSettings = SpiderSettings(theme, accent, saverActive, hapticsOn, accentAll)

    // ───────── الصلاحيات ─────────
    val requiredPermissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
            Build.VERSION.SDK_INT <= 28 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    var hasPermission by remember {
        mutableStateOf(requiredPermissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED })
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasPermission = grants.values.any { it }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (!hasPermission) permissionLauncher.launch(requiredPermissions) }

    // ───────── بيانات المكتبة ─────────
    var rawMedia by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
    var metaOverrides by remember { mutableStateOf(prefs.getMetaOverrides()) }
    var allMedia by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
    var visibleMedia by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
    var filteredMedia by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
    var folderGroups by remember { mutableStateOf<List<FolderGroup>>(emptyList()) }
    var treeListing by remember { mutableStateOf(TreeListing(emptyList(), emptyList())) }
    var isLoading by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    var tab by remember { mutableStateOf(LibTab.ALL) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var treeDir by remember { mutableStateOf(storageRoot()) }
    var selectedPlaylist by remember { mutableStateOf<String?>(null) }
    var searchInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    var favorites by remember { mutableStateOf(prefs.getFavorites()) }
    var hiddenKeys by remember { mutableStateOf(prefs.getHiddenKeys()) }
    var hiddenFolders by remember { mutableStateOf(prefs.getHiddenFolders()) }
    var historyKeys by remember { mutableStateOf(prefs.getHistoryKeys()) }
    var playlists by remember { mutableStateOf<Map<String, List<String>>>(prefs.getPlaylists()) }
    var playCounts by remember { mutableStateOf(prefs.getPlayCounts()) }
    var listenMs by remember { mutableLongStateOf(prefs.getTotalListenMs()) }
    var isGridView by remember { mutableStateOf(prefs.isGridView()) }
    var sortOption by remember { mutableStateOf(prefs.getSortOption()) }
    var isVaultUnlocked by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedKeys.isNotEmpty()

    fun reloadMedia() {
        scope.launch {
            if (rawMedia.isEmpty()) isLoading = true
            rawMedia = loadDeviceMedia(context)
            isLoading = false
            isRefreshing = false
        }
    }
    LaunchedEffect(hasPermission) { if (hasPermission) reloadMedia() }
    LaunchedEffect(rawMedia, metaOverrides) { allMedia = applyOverrides(rawMedia, metaOverrides) }
    val byKey = remember(allMedia) { allMedia.associateBy { it.uniqueKey } }
    val byKeyState by rememberUpdatedState(byKey)

    LaunchedEffect(searchInput) { delay(200); searchQuery = searchInput }

    LaunchedEffect(allMedia, hiddenKeys, hiddenFolders) {
        visibleMedia = withContext(Dispatchers.Default) {
            allMedia.filter { !hiddenKeys.contains(it.uniqueKey) && !(it.parentDir.isNotEmpty() && hiddenFolders.contains(it.parentDir)) }
        }
        folderGroups = groupFolders(allMedia, hiddenKeys, hiddenFolders)
    }
    LaunchedEffect(allMedia, tab, selectedFolder, searchQuery, favorites, hiddenKeys, hiddenFolders, historyKeys, sortOption, playCounts, playlists, selectedPlaylist) {
        filteredMedia = runLibraryQuery(
            allMedia,
            LibraryQuery(
                tab, selectedFolder, searchQuery, favorites, hiddenKeys, hiddenFolders, historyKeys, sortOption, playCounts,
                if (tab == LibTab.PLAYLISTS) selectedPlaylist?.let { playlists[it] } ?: emptyList() else null
            )
        )
    }
    LaunchedEffect(allMedia, treeDir, hiddenKeys, hiddenFolders, tab, treeMode) {
        if (tab == LibTab.FOLDERS && treeMode) treeListing = buildTreeListing(allMedia, treeDir, hiddenKeys, hiddenFolders)
    }

    fun reloadFromPrefs() {
        themeName = prefs.getThemeName(); accentName = prefs.getAccentName()
        saverManual = prefs.getBool("battery_saver", false); hapticsOn = prefs.getBool("haptics", true)
        shakeOn = prefs.getBool("shake_skip", false); skipSilence = prefs.getBool("skip_silence", false)
        crossfadeSec = prefs.getInt("crossfade_sec", 0); treeMode = prefs.getBool("tree_view", false)
        favorites = prefs.getFavorites(); hiddenKeys = prefs.getHiddenKeys(); hiddenFolders = prefs.getHiddenFolders()
        historyKeys = prefs.getHistoryKeys(); playlists = prefs.getPlaylists(); playCounts = prefs.getPlayCounts()
        listenMs = prefs.getTotalListenMs(); isGridView = prefs.isGridView(); sortOption = prefs.getSortOption()
        metaOverrides = prefs.getMetaOverrides()
    }

    // ───────── المشغل ─────────
    val exoPlayer = remember { PlayerHolder.get(context) }
    var currentItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var showVideoOverlay by remember { mutableStateOf(false) }
    var showFullAudio by remember { mutableStateOf(false) }
    var showDrive by remember { mutableStateOf(false) }
    var isMvVideoVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
    var currentPos by remember { mutableLongStateOf(exoPlayer.currentPosition.coerceAtLeast(0L)) }
    var duration by remember { mutableLongStateOf(exoPlayer.duration.coerceAtLeast(0L)) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var lastTransitionAt by remember { mutableLongStateOf(0L) }

    // مؤثرات الصوت — كسولة بالكامل (إصلاح صمت البلوتوث A2DP)
    val fx = remember { AudioFx() }
    var eqBands by remember { mutableStateOf(listOf(0.5f, 0.5f, 0.5f, 0.5f, 0.5f)) }
    var loudnessGain by remember { mutableFloatStateOf(0f) }
    var bassLevel by remember { mutableFloatStateOf(0f) }
    var virtLevel by remember { mutableFloatStateOf(0f) }
    var balanceLevel by remember { mutableFloatStateOf(0f) }
    var monoOn by remember { mutableStateOf(false) }
    var preAmp by remember { mutableFloatStateOf(0f) }
    var nightOn by remember { mutableStateOf(false) }
    var routeKey by remember { mutableStateOf("speaker") }
    val audioMgr = remember { context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }

    fun pullFx() {
        eqBands = fx.bands; loudnessGain = fx.loudness; bassLevel = fx.bassStrength; virtLevel = fx.virtStrength
        balanceLevel = fx.balance; monoOn = fx.mono; preAmp = fx.preAmpDb; nightOn = fx.nightMode
    }
    /** يطبّق التغيير ويحفظه تلقائياً لمسار الخرج الحالي (بلوتوث/سلكي/مكبر). */
    fun commitFx() {
        fx.bindSession(exoPlayer.audioSessionId)
        prefs.setString("fx_route_$routeKey", fx.serialize())
    }
    var sleepRemainingMin by remember { mutableStateOf<Int?>(null) }
    var ctrlHideSec by remember { mutableIntStateOf(prefs.getInt("ctrl_hide_sec", 4)) }

    DisposableEffect(exoPlayer) {
        val l = object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) { fx.bindSession(audioSessionId) }
        }
        exoPlayer.addListener(l)
        onDispose { exoPlayer.removeListener(l); fx.releaseAll() }
    }
    // تبديل مخرج الصوت أثناء التشغيل (بلوتوث/سلكي) بسلاسة دون إعادة تشغيل المقطع
    DisposableEffect(Unit) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val cb = object : android.media.AudioDeviceCallback() {
            private fun reroute() {
                val key = currentRouteKey(am)
                if (key != routeKey) {
                    routeKey = key
                    fx.load(prefs.getString("fx_route_$key", null))
                    pullFx()
                }
                if (crossfadeSec == 0) exoPlayer.volume = 1f
                fx.bindSession(exoPlayer.audioSessionId)
            }
            override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) = reroute()
            override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) = reroute()
        }
        routeKey = currentRouteKey(am)
        fx.load(prefs.getString("fx_route_$routeKey", null))
        pullFx()
        am.registerAudioDeviceCallback(cb, null)
        onDispose { am.unregisterAudioDeviceCallback(cb) }
    }
    // حفظ فوري لموضع الاستئناف عند الخروج/إطفاء الشاشة
    DisposableEffect(Unit) {
        MainActivity.pauseHook = {
            val it = currentItem
            if (it != null && (it.isVideo || exoPlayer.duration > 15 * 60_000L)) {
                prefs.saveResumePosition(it.uniqueKey, exoPlayer.currentPosition.coerceAtLeast(0L))
            }
        }
        onDispose { MainActivity.pauseHook = null }
    }
    LaunchedEffect(skipSilence) { exoPlayer.skipSilenceEnabled = skipSilence }
    LaunchedEffect(crossfadeSec) { if (crossfadeSec == 0) exoPlayer.volume = 1f }

    LaunchedEffect(sleepRemainingMin) {
        val mins = sleepRemainingMin
        if (mins != null && mins > 0) {
            if (mins == 1) {
                // تلاشي تدريجي للصوت في آخر 15 ثانية قبل الإيقاف
                delay(45_000L)
                for (i in 15 downTo 1) {
                    exoPlayer.volume = i / 15f
                    delay(1000L)
                }
                exoPlayer.pause()
                exoPlayer.volume = 1f
                sleepRemainingMin = null
            } else {
                delay(60_000L)
                sleepRemainingMin = mins - 1
            }
        }
    }
    LaunchedEffect(showVideoOverlay, isPlaying) { onVideoStateChanged(showVideoOverlay && isPlaying) }

    // مستمع المشغل (لا يوجد polling إلا أثناء التشغيل)
    DisposableEffect(exoPlayer) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing; currentPos = exoPlayer.currentPosition.coerceAtLeast(0L) }
            override fun onPlaybackStateChanged(state: Int) {
                duration = exoPlayer.duration.coerceAtLeast(0L)
                currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val key = mediaItem?.mediaId
                val item = key?.let { byKeyState[it] }
                currentItem = item
                if (item != null) PlayerHolder.applyContentType(exoPlayer, item.isVideo)
                if (crossfadeSec == 0) exoPlayer.volume = 1f
                lastTransitionAt = SystemClock.elapsedRealtime()
                duration = exoPlayer.duration.coerceAtLeast(0L)
                currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (item != null) {
                    historyKeys = prefs.addHistory(item.uniqueKey)
                    playCounts = prefs.incrementPlay(item.uniqueKey)
                    if (!item.isVideo) showVideoOverlay = false
                }
            }
        }
        exoPlayer.addListener(l)
        onDispose { exoPlayer.removeListener(l) }
    }
    LaunchedEffect(byKey) {
        if (currentItem == null) {
            exoPlayer.currentMediaItem?.mediaId?.let { currentItem = byKey[it] }
        }
    }

    LaunchedEffect(isPlaying, crossfadeSec) {
        var tick = 0
        var lastNow = SystemClock.elapsedRealtime()
        while (isActive && isPlaying) {
            val now = SystemClock.elapsedRealtime()
            val delta = now - lastNow
            lastNow = now
            currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            duration = exoPlayer.duration.coerceAtLeast(0L)
            tick++
            listenMs += delta
            if (tick % 30 == 0) prefs.setTotalListenMs(listenMs)
            val item = currentItem
            if (tick % 6 == 0 && item != null && (item.isVideo || duration > 15 * 60_000L)) prefs.saveResumePosition(item.uniqueKey, currentPos)

            var wait = 300L
            val cf = crossfadeSec * 1000L
            if (cf > 0 && item != null && !item.isVideo && duration > cf * 2) {
                val remaining = duration - currentPos
                val fadeOut = if (remaining < cf) remaining.toFloat() / cf else 1f
                val fadeIn = ((now - lastTransitionAt).toFloat() / cf).coerceIn(0f, 1f)
                exoPlayer.volume = minOf(fadeOut, maxOf(fadeIn, 0.05f)).coerceIn(0f, 1f)
                if (fadeOut < 1f || fadeIn < 1f) wait = 100L
            }
            delay(wait)
        }
        prefs.setTotalListenMs(listenMs)
        currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
    }

    // ───────── التشغيل ─────────
    fun playFrom(list: List<MediaItemModel>, start: MediaItemModel, forceMv: Boolean = false) {
        val idx = list.indexOfFirst { it.uniqueKey == start.uniqueKey }.coerceAtLeast(0)
        var startPos = 0L
        if (start.isVideo || start.durationMs > 15 * 60_000L) {
            val saved = prefs.getResumePosition(start.uniqueKey)
            if (saved > 3000L && (start.durationMs <= 0L || saved < start.durationMs - 5000L)) startPos = saved
        }
        PlayerHolder.ensureService(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        exoPlayer.setMediaItems(list.map { toExo(it) }, idx, startPos)
        exoPlayer.prepare()
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.play()
        currentItem = start
        if (forceMv) {
            isMvVideoVisible = true; showVideoOverlay = false; showFullAudio = true
        } else if (start.isVideo) {
            showVideoOverlay = true; showFullAudio = false
        } else showVideoOverlay = false
    }
    fun playItem(m: MediaItemModel, mv: Boolean = false) {
        val src = if (filteredMedia.any { it.uniqueKey == m.uniqueKey }) filteredMedia else visibleMedia
        playFrom(src.ifEmpty { listOf(m) }, m, mv)
    }
    fun playAdjacent(step: Int) {
        if (exoPlayer.mediaItemCount == 0) return
        exoPlayer.volume = 1f
        if (step > 0) {
            if (exoPlayer.hasNextMediaItem()) exoPlayer.seekToNextMediaItem() else exoPlayer.seekTo(0, 0L)
        } else {
            if (exoPlayer.currentPosition > 3000L) exoPlayer.seekTo(0L)
            else if (exoPlayer.hasPreviousMediaItem()) exoPlayer.seekToPreviousMediaItem()
            else exoPlayer.seekTo(exoPlayer.mediaItemCount - 1, 0L)
        }
        exoPlayer.play()
    }
    fun togglePlay() { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }
    fun playNext(m: MediaItemModel) {
        if (exoPlayer.mediaItemCount == 0) playFrom(listOf(m), m)
        else { exoPlayer.addMediaItem(exoPlayer.currentMediaItemIndex + 1, toExo(m)); toast("سيُشغَّل بعد الحالي") }
    }
    fun addToQueueEnd(m: MediaItemModel) {
        if (exoPlayer.mediaItemCount == 0) playFrom(listOf(m), m)
        else { exoPlayer.addMediaItem(toExo(m)); toast("أُضيف لنهاية القائمة") }
    }

    ShakeEffect(shakeOn && currentItem != null) { playAdjacent(1) }
    HeadsetDisconnectEffect { exoPlayer.pause() }

    // ───────── حوارات وحالات ─────────
    var menuItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var folderMenu by remember { mutableStateOf<Pair<String, String>?>(null) } // name, dir
    var pickerFor by remember { mutableStateOf<List<MediaItemModel>?>(null) }
    var renameItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var tagItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var trimItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var inspectOpen by remember { mutableStateOf(false) }
    var inspectRows by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var cleanerOpen by remember { mutableStateOf(false) }
    var cleanerResult by remember { mutableStateOf<CleanerResult?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showVaultPin by remember { mutableStateOf(false) }
    var vaultContinuation by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmDelete by remember { mutableStateOf<List<MediaItemModel>?>(null) }
    var progressTitle by remember { mutableStateOf<String?>(null) }
    var progressValue by remember { mutableStateOf<Float?>(null) }
    var plCreate by remember { mutableStateOf(false) }
    var plRename by remember { mutableStateOf<String?>(null) }
    var plDelete by remember { mutableStateOf<String?>(null) }
    var pendingOp by remember { mutableStateOf<PendingOp?>(null) }
    var pendingRingtone by remember { mutableStateOf<android.net.Uri?>(null) }
    var voiceForDrive by remember { mutableStateOf(false) }
    var showSplash by remember { mutableStateOf(true) }

    fun clearSelection() { selectedKeys = emptySet() }

    fun inspect(m: MediaItemModel) {
        inspectOpen = true; inspectRows = null
        scope.launch { inspectRows = inspectMedia(context, m) }
    }

    val senderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val op = pendingOp
        pendingOp = null
        if (op != null && res.resultCode == android.app.Activity.RESULT_OK) {
            when (op.kind) {
                0 -> {
                    val r = applyRename(context, op.items.first(), op.newName ?: op.items.first().title)
                    if (r.done) toast("تم تغيير الاسم ✓") else toast(r.error ?: "تعذر تغيير الاسم")
                }
                1 -> if (Build.VERSION.SDK_INT < 30) {
                    val r = deleteLegacy(context, op.items.map { it.uri })
                    if (!r.done) toast(r.error ?: "تعذر الحذف")
                }
            }
            clearSelection()
            reloadMedia()
        }
    }
    fun launchSender(sender: android.content.IntentSender, op: PendingOp) {
        pendingOp = op
        senderLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }
    fun requestDelete(items: List<MediaItemModel>) {
        if (items.isEmpty()) return
        val uris = items.map { it.uri }
        if (Build.VERSION.SDK_INT >= 30) {
            deleteRequestSender(context, uris)?.let { launchSender(it, PendingOp(1, items)) }
        } else {
            val r = deleteLegacy(context, uris)
            when {
                r.done -> { toast("تم الحذف ✓"); clearSelection(); reloadMedia() }
                r.sender != null -> launchSender(r.sender, PendingOp(1, items))
                else -> toast(r.error ?: "تعذر الحذف")
            }
        }
    }
    fun requestRename(item: MediaItemModel, newName: String) {
        if (Build.VERSION.SDK_INT >= 30) {
            writeRequestSender(context, listOf(item.uri))?.let { launchSender(it, PendingOp(0, listOf(item), newName)) }
        } else {
            val r = applyRename(context, item, newName)
            when {
                r.done -> { toast("تم تغيير الاسم ✓"); reloadMedia() }
                r.sender != null -> launchSender(r.sender, PendingOp(0, listOf(item), newName))
                else -> toast(r.error ?: "تعذر تغيير الاسم")
            }
        }
    }
    fun ringtoneFor(uri: android.net.Uri) {
        if (!canWriteSettings(context)) {
            pendingRingtone = uri
            toast("فعّل «تعديل إعدادات النظام» لـ SpiderPlay ثم اضغط تعيين نغمة مرة أخرى")
            runCatching { context.startActivity(writeSettingsIntent(context)) }
        } else toast(if (setAsRingtone(context, uri)) "تم تعيين النغمة 🔔" else "تعذر تعيين النغمة")
    }
    fun extractAudio(m: MediaItemModel) {
        progressTitle = "استخراج الصوت من «${m.title}»"; progressValue = 0f
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                extractAudioRange(context, m.uri, 0L, Long.MAX_VALUE, m.title, "SpiderPlay_Audio", false) { progressValue = it }
            }
            progressTitle = null; progressValue = null
            r.onSuccess { toast("تم الحفظ في Music/SpiderPlay_Audio ✓"); reloadMedia() }.onFailure { toast("⚠️ ${it.message}") }
        }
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
        if (!text.isNullOrBlank()) {
            if (voiceForDrive) {
                val match = visibleMedia.firstOrNull { it.title.contains(text, true) || it.subtitle.contains(text, true) }
                if (match != null) { playFrom(visibleMedia.filter { !it.isVideo }.ifEmpty { listOf(match) }, match, forceMv = false); toast("تشغيل: ${match.title}") }
                else toast("لم أجد «$text»")
            } else { searchInput = text; tab = LibTab.ALL }
        }
    }
    fun startVoice(forDrive: Boolean) {
        voiceForDrive = forDrive
        runCatching { voiceLauncher.launch(voiceSearchIntent()) }.onFailure { toast("البحث الصوتي غير متاح على هذا الجهاز") }
    }
    val allFilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    fun savePlaylists(m: Map<String, List<String>>) { playlists = m; prefs.savePlaylists(m) }
    fun addToPlaylist(name: String, items: List<MediaItemModel>) {
        val cur = playlists[name].orEmpty()
        val add = items.map { it.uniqueKey }.filter { !cur.contains(it) }
        savePlaylists(LinkedHashMap(playlists).also { it[name] = cur + add })
        toast("أُضيف ${add.size} إلى «$name»")
    }
    fun requireVault(then: () -> Unit) {
        if (prefs.getVaultPin() == null) { vaultContinuation = then; showVaultPin = true } else then()
    }

    // ───────── اختصارات الأيقونة ─────────
    LaunchedEffect(shortcut, allMedia.isNotEmpty()) {
        if (shortcut == null) return@LaunchedEffect
        when (shortcut) {
            "favorites" -> { tab = LibTab.FAVORITES; onShortcutConsumed() }
            "music" -> { tab = LibTab.MUSIC; onShortcutConsumed() }
            "last" -> if (allMedia.isNotEmpty()) {
                val last = historyKeys.firstNotNullOfOrNull { byKey[it] }
                if (last != null) playFrom(visibleMedia.ifEmpty { listOf(last) }, last)
                onShortcutConsumed()
            }
            else -> onShortcutConsumed()
        }
    }

    // ───────── زر الرجوع ─────────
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

    // ───────── واجهة المستخدم ─────────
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
                    selectedFolder = selectedFolder, onSelectFolder = { selectedFolder = it },
                    treeMode = treeMode, onTreeMode = { treeMode = it; prefs.setBool("tree_view", it) },
                    treeDir = treeDir, onTreeDir = { treeDir = it }, treeListing = treeListing,
                    folderGroups = folderGroups, onFolderLong = { name, dir -> folderMenu = name to dir },
                    searchInput = searchInput, onSearch = { searchInput = it }, onVoice = { startVoice(false) },
                    sortOption = sortOption, onSort = { sortOption = it; prefs.setSortOption(it) },
                    isGridView = isGridView, onGrid = { isGridView = !isGridView; prefs.setGridView(isGridView) },
                    filtered = filteredMedia, visible = visibleMedia, favorites = favorites, hiddenKeys = hiddenKeys,
                    historyKeys = historyKeys, playCounts = playCounts,
                    playlists = playlists, selectedPlaylist = selectedPlaylist, onSelectPlaylist = { selectedPlaylist = it },
                    onPlaylistNew = { plCreate = true }, onPlaylistRename = { plRename = it }, onPlaylistDelete = { plDelete = it },
                    onPlaylistPlay = { name ->
                        val list = playlists[name].orEmpty().mapNotNull { byKey[it] }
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
                    pinExists = prefs.getVaultPin() != null
                )
            }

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
            if (showQueue) QueueSheet(exoPlayer) { showQueue = false }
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

            if (showSettings) {
                SettingsSheet(
                    ui = SettingsUi(
                        theme, accent, saverManual, saverActive, hapticsOn, shakeOn, skipSilence, crossfadeSec, listenMs,
                        playCounts.values.sum(), hiddenFolders.toList(), allFilesAccessGranted(), battery.level,
                        controlsHideSec = ctrlHideSec,
                        topItems = playCounts.entries.sortedByDescending { it.value }.take(5).mapNotNull { e ->
                            allMedia.firstOrNull { it.uniqueKey == e.key }?.let { "${it.title} — ${e.value}×" }
                        },
                        accentAll = accentAll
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
                        onBackup = { backupCreate.launch("SpiderPlay-backup.json") },
                        onRestore = { backupOpen.launch(arrayOf("application/json", "text/plain", "*/*")) },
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
                        onGrantAllFiles = { allFilesLauncher.launch(allFilesAccessIntent(context)) },
                        onDriveMode = { showDrive = true },
                        onControlsHide = { v -> ctrlHideSec = v; prefs.setInt("ctrl_hide_sec", v) },
                        onAccentAll = { v -> accentAll = v; prefs.setInt("accent_all", if (v) 1 else 0) }
                    ),
                    onDismiss = { showSettings = false }
                )
            }

            if (showSplash) GlassSplash { showSplash = false }
        }
    }
}
