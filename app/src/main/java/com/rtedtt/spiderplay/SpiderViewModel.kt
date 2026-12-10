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
import android.app.Application
import android.content.IntentSender
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock


typealias ProgressMap = Map<String, Float>
typealias ItemMap = Map<String, MediaItemModel>

/** مرشحات سريعة للمكتبة. */
enum class OnlineTab(val label: String) { ALL("الكل"), YOUTUBE("YouTube"), GOOGLE("Google"), SHORTS("Shorts") }

enum class QuickFilter(val label: String) {
    ALL("الكل"), HQ("HD / 4K"), SHORT("قصير < 1د"), LONG("طويل > 10د"), UNSEEN("غير مُشاهد")
}

/** أسماء القوائم الذكية (تبدأ بـ ✦ وتُحسب تلقائياً ولا تُحفظ في الإعدادات). */
const val SMART_PREFIX = "✦ "
fun isSmartPlaylist(name: String) = name.startsWith(SMART_PREFIX)

/**
 * حالة التطبيق ومنطقه: المكتبة، الفلاتر، المشغل، مؤثرات الصوت، القوائم، الخزنة…
 * تعيش عبر تدوير الشاشة. الواجهة (MainActivity / AppOverlays) تقرأ الحالة فقط.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class SpiderViewModel(app: Application) : AndroidViewModel(app) {
    val context: Context get() = getApplication<Application>()
    val scope: CoroutineScope get() = viewModelScope
    val prefs = SpiderPrefsManager(app)
    val exoPlayer: ExoPlayer = PlayerHolder.get(app)
    val fx = AudioFx()

    // ───── روابط من النشاط (المشغلات التي تحتاج Activity) ─────
    var senderHook: (IntentSender) -> Unit = {}
    var notifHook: () -> Unit = {}
    var openIntentHook: (Intent) -> Unit = {}

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    // ───── الإعدادات والثيم ─────
    var themeName by mutableStateOf(prefs.getThemeName())
    var accentName by mutableStateOf(prefs.getAccentName())
    var saverManual by mutableStateOf(prefs.getBool("battery_saver", false))
    var hapticsOn by mutableStateOf(prefs.getBool("haptics", true))
    var shakeOn by mutableStateOf(prefs.getBool("shake_skip", false))
    var skipSilence by mutableStateOf(prefs.getBool("skip_silence", false))
    var crossfadeSec by mutableIntStateOf(prefs.getInt("crossfade_sec", 0))
    var treeMode by mutableStateOf(prefs.getBool("tree_view", false))
    var accentAll by mutableStateOf(prefs.getInt("accent_all", 0) == 1)
    var ctrlHideSec by mutableIntStateOf(prefs.getInt("ctrl_hide_sec", 4))
    var amoledOn by mutableStateOf(prefs.getInt("amoled", 0) == 1)
    var replayGainOn by mutableStateOf(prefs.getInt("replaygain", 1) == 1)
    var doubleTapSec by mutableIntStateOf(prefs.getInt("double_tap_sec", 10))
    var hasPermission by mutableStateOf(false)

    // ───── أونلاين + شورتس + شريط الفيديو ─────
    var showOnline by mutableStateOf(false)
    var onlineQuery by mutableStateOf("")
    var onlineResults by mutableStateOf<List<OnlineTrack>>(emptyList())
    var onlineLoading by mutableStateOf(false)
    var onlineError by mutableStateOf<String?>(null)
    var onlineOffline by mutableStateOf(false)
    var onlineHistory by mutableStateOf((prefs.getString("yt_history", "") ?: "").split("|").filter { it.isNotBlank() })
    var downloadProgress: ProgressMap by mutableStateOf(emptyMap())
    var downloadedIds by mutableStateOf((prefs.getString("yt_downloaded", "") ?: "").split("|").filter { it.isNotBlank() }.toSet())
    var streamQualityOrd by mutableIntStateOf(prefs.getInt("yt_quality", 1).coerceIn(0, 2))
    var cacheMb by mutableLongStateOf(0L)
    val onlineItems = HashMap<String, MediaItemModel>()
    private var onlineRetry = 0
    var showShorts by mutableStateOf(false)
    var onlineTab by mutableStateOf(OnlineTab.ALL)
    var onlineNext by mutableStateOf<String?>(null)
    var onlineLoadingMore by mutableStateOf(false)
    var onlineShorts by mutableStateOf<List<OnlineTrack>>(emptyList())
    var webQuery by mutableStateOf("")
    var webDetectedId by mutableStateOf<String?>(null)
    var dlSheetTrack by mutableStateOf<OnlineTrack?>(null)
    var dlOptions by mutableStateOf<DownloadOptions?>(null)
    var dlOptionsLoading by mutableStateOf(false)
    var wifiOnly by mutableStateOf(prefs.getInt("wifi_only", 0) == 1)
    var autoOpenPlayer by mutableStateOf(prefs.getInt("auto_open_player", 1) == 1)
    private val downloadJobs = HashMap<String, Job>()
    private val dlMutex = Mutex()
    var volumePct by mutableIntStateOf(100)
    var volumeHudVisible by mutableStateOf(false)
    private var hudJob: Job? = null
    var barButtons by mutableStateOf((prefs.getString("bar_buttons", "rotate,lock,speed,audio") ?: "").split(",").filter { it.isNotBlank() }.take(4))

    // ───── بيانات المكتبة ─────
    var rawMedia by mutableStateOf<List<MediaItemModel>>(emptyList())
    var metaOverrides by mutableStateOf(prefs.getMetaOverrides())
    var allMedia by mutableStateOf<List<MediaItemModel>>(emptyList())
    var byKey: ItemMap by mutableStateOf(emptyMap())
    var visibleMedia by mutableStateOf<List<MediaItemModel>>(emptyList())
    var filteredMedia by mutableStateOf<List<MediaItemModel>>(emptyList())
    var folderGroups by mutableStateOf<List<FolderGroup>>(emptyList())
    var treeListing by mutableStateOf(TreeListing(emptyList(), emptyList()))
    var isLoading by mutableStateOf(false)
    var isRefreshing by mutableStateOf(false)

    var tab by mutableStateOf(LibTab.ALL)
    var selectedFolder by mutableStateOf<String?>(null)
    var treeDir by mutableStateOf(storageRoot())
    var selectedPlaylist by mutableStateOf<String?>(null)
    var searchInput by mutableStateOf("")
    var searchQuery by mutableStateOf("")
    var quickFilter by mutableStateOf(QuickFilter.ALL)

    var favorites by mutableStateOf(prefs.getFavorites())
    var hiddenKeys by mutableStateOf(prefs.getHiddenKeys())
    var hiddenFolders by mutableStateOf(prefs.getHiddenFolders())
    var lockedFolders by mutableStateOf(readLockedFolders())
    var historyKeys by mutableStateOf(prefs.getHistoryKeys())
    var playlists: Map<String, List<String>> by mutableStateOf(prefs.getPlaylists())
    var smartPlaylists: Map<String, List<String>> by mutableStateOf(emptyMap())
    var playCounts by mutableStateOf(prefs.getPlayCounts())
    var listenMs by mutableLongStateOf(prefs.getTotalListenMs())
    var isGridView by mutableStateOf(prefs.isGridView())
    var sortOption by mutableStateOf(prefs.getSortOption())
    var isVaultUnlocked by mutableStateOf(false)
    var unlockedFolders by mutableStateOf<Set<String>>(emptySet())
    var selectedKeys by mutableStateOf<Set<String>>(emptySet())
    val selectionMode: Boolean get() = selectedKeys.isNotEmpty()

    /** القوائم المعروضة: الذكية أولاً ثم قوائم المستخدم. */
    val allPlaylists: Map<String, List<String>>
        get() = LinkedHashMap<String, List<String>>().also { it.putAll(smartPlaylists); it.putAll(playlists) }

    private fun readLockedFolders(): Set<String> =
        (prefs.getString("locked_folders", "") ?: "").split("|").filter { it.isNotBlank() }.toSet()

    fun toggleFolderLock(dir: String) {
        lockedFolders = if (lockedFolders.contains(dir)) lockedFolders - dir else lockedFolders + dir
        prefs.setString("locked_folders", lockedFolders.joinToString("|"))
    }

    // ───── المشغل ─────
    var currentItem by mutableStateOf<MediaItemModel?>(null)
    var showVideoOverlay by mutableStateOf(false)
    var showFullAudio by mutableStateOf(false)
    var showDrive by mutableStateOf(false)
    var isMvVideoVisible by mutableStateOf(true)
    var isPlaying by mutableStateOf(exoPlayer.isPlaying)
    var currentPos by mutableLongStateOf(exoPlayer.currentPosition.coerceAtLeast(0L))
    var duration by mutableLongStateOf(exoPlayer.duration.coerceAtLeast(0L))
    var playbackSpeed by mutableFloatStateOf(1.0f)
    var lastTransitionAt by mutableLongStateOf(0L)
    var sleepRemainingMin by mutableStateOf<Int?>(null)
    private var replayGainDb: Float? = null

    val videoActive: Boolean get() = showVideoOverlay && isPlaying

    // ───── مؤثرات الصوت ─────
    var eqBands by mutableStateOf(listOf(0.5f, 0.5f, 0.5f, 0.5f, 0.5f))
    var loudnessGain by mutableFloatStateOf(0f)
    var bassLevel by mutableFloatStateOf(0f)
    var virtLevel by mutableFloatStateOf(0f)
    var balanceLevel by mutableFloatStateOf(0f)
    var monoOn by mutableStateOf(false)
    var preAmp by mutableFloatStateOf(0f)
    var nightOn by mutableStateOf(false)
    var routeKey by mutableStateOf("speaker")

    fun pullFx() {
        eqBands = fx.bands; loudnessGain = fx.loudness; bassLevel = fx.bassStrength; virtLevel = fx.virtStrength
        balanceLevel = fx.balance; monoOn = fx.mono; preAmp = fx.preAmpDb; nightOn = fx.nightMode
    }

    /** يطبّق التغيير ويحفظه تلقائياً لمسار الخرج الحالي (بلوتوث/سلكي/مكبر). */
    fun commitFx() {
        fx.bindSession(exoPlayer.audioSessionId)
        prefs.setString("fx_route_$routeKey", fx.serialize())
    }

    // ───── الحوارات والحالات المؤقتة ─────
    var menuItem by mutableStateOf<MediaItemModel?>(null)
    var folderMenu by mutableStateOf<Pair<String, String>?>(null)
    var pickerFor by mutableStateOf<List<MediaItemModel>?>(null)
    var renameItem by mutableStateOf<MediaItemModel?>(null)
    var tagItem by mutableStateOf<MediaItemModel?>(null)
    var batchTagItems by mutableStateOf<List<MediaItemModel>?>(null)
    var trimItem by mutableStateOf<MediaItemModel?>(null)
    var inspectOpen by mutableStateOf(false)
    var inspectRows by mutableStateOf<List<Pair<String, String>>?>(null)
    var cleanerOpen by mutableStateOf(false)
    var cleanerResult by mutableStateOf<CleanerResult?>(null)
    var showSettings by mutableStateOf(false)
    var showQueue by mutableStateOf(false)
    var showEq by mutableStateOf(false)
    var showSleep by mutableStateOf(false)
    var showVaultPin by mutableStateOf(false)
    var vaultContinuation by mutableStateOf<(() -> Unit)?>(null)
    var confirmDelete by mutableStateOf<List<MediaItemModel>?>(null)
    var progressTitle by mutableStateOf<String?>(null)
    var progressValue by mutableStateOf<Float?>(null)
    var plCreate by mutableStateOf(false)
    var plRename by mutableStateOf<String?>(null)
    var plDelete by mutableStateOf<String?>(null)
    var pendingOp by mutableStateOf<PendingOp?>(null)
    var pendingRingtone by mutableStateOf<android.net.Uri?>(null)
    var voiceForDrive by mutableStateOf(false)
    var showSplash by mutableStateOf(true)

    // ───── مراقب MediaStore + مسارات الصوت ─────
    private var observerJob: Job? = null
    private val storeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            observerJob?.cancel()
            observerJob = viewModelScope.launch {
                delay(1500)
                if (hasPermission) reloadMedia()
            }
        }
    }
    private val audioMgr = app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    private val deviceCb = object : android.media.AudioDeviceCallback() {
        private fun reroute() {
            val key = currentRouteKey(audioMgr)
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

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) { fx.bindSession(audioSessionId) }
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
            val item = key?.let { byKey[it] ?: onlineItems[it] }
            currentItem = item
            replayGainDb = null
            onlineRetry = 0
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
        // ReplayGain: نقرأ وسم REPLAYGAIN_TRACK_GAIN (ID3/Vorbis) ونخفّض الصوت فقط لتفادي التشويه
        override fun onMetadata(metadata: androidx.media3.common.Metadata) {
            var gain: Float? = null
            for (i in 0 until metadata.length()) {
                val e = metadata.get(i)
                if (e is androidx.media3.extractor.metadata.id3.TextInformationFrame &&
                    e.description.equals("REPLAYGAIN_TRACK_GAIN", true)
                ) gain = parseGainDb(e.values.firstOrNull())
                if (e is androidx.media3.extractor.metadata.vorbis.VorbisComment &&
                    e.key.equals("REPLAYGAIN_TRACK_GAIN", true)
                ) gain = parseGainDb(e.value)
            }
            if (gain != null) { replayGainDb = gain; applyReplayGain() }
        }
        // ملف تالف: إشعار سريع ثم الانتقال للتالي دون توقف المشغل
        override fun onPlayerError(error: PlaybackException) {
            val uri = exoPlayer.currentMediaItem?.localConfiguration?.uri
            if (uri?.scheme == "spiderolx") {
                // رابط أونلاين انتهت صلاحيته أو انقطع: أعد جلبه مرة واحدة بسلاسة
                val id = uri.schemeSpecificPart.removePrefix("//")
                if (onlineRetry < 1) {
                    onlineRetry++
                    YouTubeAudioEngine.invalidate(id)
                    exoPlayer.prepare(); exoPlayer.play()
                    return
                }
                toast(if (YouTubeAudioEngine.isOnline(context)) "تعذر بث هذا المقطع — تخطي للتالي" else "انقطع الاتصال — شغّل من المكتبة الأوفلاين")
            } else toast("⚠️ تعذر تشغيل هذا الملف — تم التخطي للتالي")
            if (exoPlayer.hasNextMediaItem()) {
                exoPlayer.seekToNextMediaItem()
                exoPlayer.prepare()
                exoPlayer.play()
            }
        }
    }

    private fun parseGainDb(s: String?): Float? =
        s?.replace("dB", "", true)?.trim()?.toFloatOrNull()

    fun applyReplayGain() {
        if (!replayGainOn || crossfadeSec != 0) return
        val g = replayGainDb ?: return
        exoPlayer.volume = Math.pow(10.0, g / 20.0).toFloat().coerceIn(0.05f, 1f)
    }

    init {
        YouTubeAudioEngine.quality = StreamQuality.entries[streamQualityOrd]
        exoPlayer.addListener(playerListener)
        runCatching { app.contentResolver.registerContentObserver(MediaStore.Files.getContentUri("external"), true, storeObserver) }
        routeKey = currentRouteKey(audioMgr)
        fx.load(prefs.getString("fx_route_$routeKey", null))
        pullFx()
        audioMgr.registerAudioDeviceCallback(deviceCb, null)
        startPipelines()
    }

    override fun onCleared() {
        exoPlayer.removeListener(playerListener)
        runCatching { audioMgr.unregisterAudioDeviceCallback(deviceCb) }
        runCatching { context.contentResolver.unregisterContentObserver(storeObserver) }
        fx.releaseAll()
        super.onCleared()
    }

    /** حفظ فوري لموضع الاستئناف عند الخروج/إطفاء الشاشة. */
    fun persistResume() {
        val it = currentItem ?: return
        if (it.isVideo || exoPlayer.duration > 15 * 60_000L) {
            prefs.saveResumePosition(it.uniqueKey, exoPlayer.currentPosition.coerceAtLeast(0L))
        }
    }

    // ───── خطوط المعالجة التفاعلية (بدل LaunchedEffect) ─────
    private fun startPipelines() {
        viewModelScope.launch {
            snapshotFlow { rawMedia to metaOverrides }.collectLatest { (raw, meta) ->
                val merged = applyOverrides(raw, meta)
                allMedia = merged
                byKey = merged.associateBy { it.uniqueKey }
                if (currentItem == null) exoPlayer.currentMediaItem?.mediaId?.let { currentItem = byKey[it] }
            }
        }
        viewModelScope.launch { snapshotFlow { searchInput }.collectLatest { delay(200); searchQuery = it } }
        viewModelScope.launch {
            snapshotFlow { Triple(allMedia, hiddenKeys, hiddenFolders) }.collectLatest { (all, hk, hf) ->
                visibleMedia = withContext(Dispatchers.Default) {
                    all.filter { !hk.contains(it.uniqueKey) && !(it.parentDir.isNotEmpty() && hf.contains(it.parentDir)) }
                }
                folderGroups = groupFolders(all, hk, hf)
            }
        }
        // القوائم الذكية
        viewModelScope.launch {
            snapshotFlow { Pair(visibleMedia, playCounts) }.collectLatest { (vis, counts) ->
                smartPlaylists = withContext(Dispatchers.Default) {
                    val m = LinkedHashMap<String, List<String>>()
                    m[SMART_PREFIX + "أُضيف حديثاً"] = vis.sortedByDescending { it.dateAdded }.take(50).map { it.uniqueKey }
                    m[SMART_PREFIX + "الأكثر تشغيلاً"] = counts.entries.sortedByDescending { it.value }
                        .map { it.key }.filter { k -> vis.any { it.uniqueKey == k } }.take(50)
                    m[SMART_PREFIX + "لم تُشغَّل بعد"] = vis.filter { (counts[it.uniqueKey] ?: 0) == 0 }.take(100).map { it.uniqueKey }
                    m[SMART_PREFIX + "مقاطع طويلة +20د"] = vis.filter { it.durationMs > 20 * 60_000L }.sortedByDescending { it.durationMs }.map { it.uniqueKey }
                    m
                }
            }
        }
        viewModelScope.launch {
            snapshotFlow {
                listOf<Any?>(
                    allMedia, tab, selectedFolder, searchQuery, favorites, hiddenKeys, hiddenFolders, historyKeys,
                    sortOption, playCounts, playlists, smartPlaylists, selectedPlaylist, quickFilter
                )
            }.collectLatest {
                val base = runLibraryQuery(
                    allMedia,
                    LibraryQuery(
                        tab, selectedFolder, searchQuery, favorites, hiddenKeys, hiddenFolders, historyKeys, sortOption, playCounts,
                        if (tab == LibTab.PLAYLISTS) selectedPlaylist?.let { allPlaylists[it] } ?: emptyList() else null
                    )
                )
                filteredMedia = applyQuickFilter(base, quickFilter)
            }
        }
        viewModelScope.launch {
            snapshotFlow { listOf<Any?>(allMedia, treeDir, hiddenKeys, hiddenFolders, tab, treeMode) }.collectLatest {
                if (tab == LibTab.FOLDERS && treeMode) treeListing = buildTreeListing(allMedia, treeDir, hiddenKeys, hiddenFolders)
            }
        }
        viewModelScope.launch { snapshotFlow { skipSilence }.collectLatest { exoPlayer.skipSilenceEnabled = it } }
        viewModelScope.launch { snapshotFlow { crossfadeSec }.collectLatest { if (it == 0) exoPlayer.volume = 1f } }
        // مؤقت النوم مع تلاشي آخر 15 ثانية
        viewModelScope.launch {
            snapshotFlow { sleepRemainingMin }.collectLatest { mins ->
                if (mins != null && mins > 0) {
                    if (mins == 1) {
                        delay(45_000L)
                        for (i in 15 downTo 1) { exoPlayer.volume = i / 15f; delay(1000L) }
                        exoPlayer.pause()
                        exoPlayer.volume = 1f
                        sleepRemainingMin = null
                    } else {
                        delay(60_000L)
                        sleepRemainingMin = mins - 1
                    }
                }
            }
        }
        // حلقة التقدم أثناء التشغيل فقط
        viewModelScope.launch {
            snapshotFlow { isPlaying to crossfadeSec }.collectLatest { (playing, cfSec) ->
                var tick = 0
                var lastNow = SystemClock.elapsedRealtime()
                while (playing) {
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
                    val cf = cfSec * 1000L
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
        }
    }

    fun applyQuickFilter(list: List<MediaItemModel>, f: QuickFilter): List<MediaItemModel> = when (f) {
        QuickFilter.ALL -> list
        QuickFilter.HQ -> list.filter { it.isVideo && it.durationMs > 0 && it.sizeBytes * 1000f / it.durationMs > 1_000_000f }
        QuickFilter.SHORT -> list.filter { it.durationMs in 1 until 60_000L }
        QuickFilter.LONG -> list.filter { it.durationMs > 10 * 60_000L }
        QuickFilter.UNSEEN -> list.filter { !historyKeys.contains(it.uniqueKey) && (playCounts[it.uniqueKey] ?: 0) == 0 }
    }

    // ───── المكتبة ─────
    fun reloadMedia() {
        viewModelScope.launch {
            if (rawMedia.isEmpty()) isLoading = true
            rawMedia = loadDeviceMedia(context)
            isLoading = false
            isRefreshing = false
        }
    }

    fun reloadFromPrefs() {
        themeName = prefs.getThemeName(); accentName = prefs.getAccentName()
        saverManual = prefs.getBool("battery_saver", false); hapticsOn = prefs.getBool("haptics", true)
        shakeOn = prefs.getBool("shake_skip", false); skipSilence = prefs.getBool("skip_silence", false)
        crossfadeSec = prefs.getInt("crossfade_sec", 0); treeMode = prefs.getBool("tree_view", false)
        favorites = prefs.getFavorites(); hiddenKeys = prefs.getHiddenKeys(); hiddenFolders = prefs.getHiddenFolders()
        historyKeys = prefs.getHistoryKeys(); playlists = prefs.getPlaylists(); playCounts = prefs.getPlayCounts()
        listenMs = prefs.getTotalListenMs(); isGridView = prefs.isGridView(); sortOption = prefs.getSortOption()
        metaOverrides = prefs.getMetaOverrides(); lockedFolders = readLockedFolders()
    }

    fun clearSelection() { selectedKeys = emptySet() }

    // ───── التشغيل ─────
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
        ) notifHook()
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
        if (!m.isVideo && autoOpenPlayer) showFullAudio = true   // صفحة الاستماع تفتح فوراً عند تشغيل أي أغنية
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

    fun toggleFavorite(m: MediaItemModel) { favorites = prefs.toggleFavorite(m.uniqueKey) }

    fun inspect(m: MediaItemModel) {
        inspectOpen = true; inspectRows = null
        viewModelScope.launch { inspectRows = inspectMedia(context, m) }
    }

    // ───── حذف/تسمية/نغمة ─────
    private fun launchSender(sender: IntentSender, op: PendingOp) {
        pendingOp = op
        senderHook(sender)
    }

    /** يُستدعى من النشاط بعد عودة نتيجة نافذة النظام. */
    fun onSenderResult(ok: Boolean) {
        val op = pendingOp
        pendingOp = null
        if (op != null && ok) {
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
            runCatching { openIntentHook(writeSettingsIntent(context)) }
        } else toast(if (setAsRingtone(context, uri)) "تم تعيين النغمة 🔔" else "تعذر تعيين النغمة")
    }

    fun extractAudio(m: MediaItemModel) {
        progressTitle = "استخراج الصوت من «${m.title}»"; progressValue = 0f
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                extractAudioRange(context, m.uri, 0L, Long.MAX_VALUE, m.title, "SpiderPlay_Audio", false) { progressValue = it }
            }
            progressTitle = null; progressValue = null
            r.onSuccess { toast("تم الحفظ في Music/SpiderPlay_Audio ✓"); reloadMedia() }.onFailure { toast("⚠️ ${it.message}") }
        }
    }

    /** استخراج جماعي بالتتابع في الخلفية دون إيقاف المشغل. */
    fun extractAudioBatch(items: List<MediaItemModel>) {
        val videos = items.filter { it.isVideo }
        if (videos.isEmpty()) { toast("حدّد ملفات فيديو أولاً"); return }
        viewModelScope.launch {
            var ok = 0
            videos.forEachIndexed { i, m ->
                progressTitle = "استخراج ${i + 1}/${videos.size}: ${m.title}"; progressValue = 0f
                val r = withContext(Dispatchers.IO) {
                    extractAudioRange(context, m.uri, 0L, Long.MAX_VALUE, m.title, "SpiderPlay_Audio", false) { progressValue = it }
                }
                if (r.isSuccess) ok++
            }
            progressTitle = null; progressValue = null
            toast("تم استخراج $ok من ${videos.size} → Music/SpiderPlay_Audio ✓")
            clearSelection()
            reloadMedia()
        }
    }

    /** تعديل جماعي للفنان/الغلاف: العنوان الأصلي يبقى كما هو. */
    fun applyBatchTags(items: List<MediaItemModel>, artist: String?, cover: android.net.Uri?) {
        viewModelScope.launch {
            items.forEach { m ->
                val old = metaOverrides[m.uniqueKey]
                val coverPath = if (cover != null) copyCoverImage(context, cover, m.uniqueKey) else old?.coverPath
                prefs.setMetaOverride(m.uniqueKey, MetaOverride(old?.title ?: m.title, artist?.takeIf { it.isNotBlank() } ?: (old?.artist ?: m.subtitle), coverPath))
            }
            metaOverrides = prefs.getMetaOverrides()
            batchTagItems = null
            clearSelection()
            SpiderWidget.refresh(context)
            toast("تم تعديل ${items.size} ملف ✓")
        }
    }

    // ───── الصوت 0–300%: حتى 100% صوت النظام، وما فوقها تضخيم LoudnessEnhancer ─────
    fun currentVolumePct(): Int {
        if (fx.loudness > 0.01f) return 100 + (fx.loudness * 200f).toInt()
        val max = audioMgr.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (audioMgr.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100f / max).toInt()
    }

    fun stepVolume(dir: Int) {
        val cur = currentVolumePct()
        val step = if (cur > 100 || (cur == 100 && dir > 0)) 10 else 7
        applyVolumePct((cur + dir * step).coerceIn(0, 300))
    }

    fun applyVolumePct(pct: Int) {
        val p = pct.coerceIn(0, 300)
        val max = audioMgr.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        if (p <= 100) {
            fx.loudness = 0f
            audioMgr.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.round(p / 100f * max), 0)
        } else {
            audioMgr.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, max, 0)
            fx.loudness = (p - 100) / 200f
        }
        loudnessGain = fx.loudness
        commitFx()
        volumePct = p
        volumeHudVisible = true
        hudJob?.cancel()
        hudJob = viewModelScope.launch { delay(1500); volumeHudVisible = false }
    }

    // ───── أونلاين ─────
    fun searchOnline(q: String) {
        val query = q.trim()
        if (query.isEmpty()) return
        // لصق رابط يوتيوب مباشرة: افتح نافذة التحميل
        YouTubeAudioEngine.parseVideoId(query)?.let { openSheetForId(it); return }
        onlineHistory = (listOf(query) + onlineHistory.filter { it != query }).take(8)
        prefs.setString("yt_history", onlineHistory.joinToString("|"))
        if (onlineTab == OnlineTab.GOOGLE) { webQuery = query; return }
        if (!YouTubeAudioEngine.isOnline(context)) { onlineOffline = true; return }
        onlineOffline = false; onlineLoading = true; onlineError = null
        onlineResults = emptyList(); onlineNext = null; onlineShorts = emptyList()
        viewModelScope.launch {
            val shortsOnly = onlineTab == OnlineTab.SHORTS
            val p = YouTubeAudioEngine.search(query, if (shortsOnly) SearchFilter.SHORTS else SearchFilter.ALL)
            onlineResults = p.tracks; onlineNext = p.next
            if (onlineTab == OnlineTab.ALL) {
                onlineShorts = runCatching { YouTubeAudioEngine.search(query, SearchFilter.SHORTS).tracks.filter { it.isShort }.take(12) }.getOrDefault(emptyList())
            }
            onlineLoading = false
            if (p.tracks.isEmpty()) onlineError = "لم نجد نتائج — تأكد من الاتصال أو جرّب كلمات أخرى"
        }
    }

    /** تصفح لا نهائي: يجلب الدفعة التالية بالـ continuation token. */
    fun loadMoreOnline() {
        val tok = onlineNext ?: return
        if (onlineLoadingMore || onlineLoading) return
        onlineLoadingMore = true
        viewModelScope.launch {
            val p = YouTubeAudioEngine.search(onlineQuery, if (onlineTab == OnlineTab.SHORTS) SearchFilter.SHORTS else SearchFilter.ALL, tok)
            onlineResults = (onlineResults + p.tracks).distinctBy { it.videoId }
            onlineNext = p.next
            onlineLoadingMore = false
        }
    }

    fun selectOnlineTab(t: OnlineTab) {
        onlineTab = t
        if (t != OnlineTab.GOOGLE && onlineQuery.isNotBlank()) searchOnline(onlineQuery)
    }

    fun clearOnlineHistory() { onlineHistory = emptyList(); prefs.setString("yt_history", "") }
    fun removeOnlineHistory(q: String) { onlineHistory = onlineHistory.filter { it != q }; prefs.setString("yt_history", onlineHistory.joinToString("|")) }

    fun onlineIdOf(m: MediaItemModel?): String? =
        m?.takeIf { it.uri.scheme == "spiderolx" }?.uri?.schemeSpecificPart?.removePrefix("//")

    fun playOnline(t: OnlineTrack) {
        if (!YouTubeAudioEngine.isOnline(context)) { onlineOffline = true; return }
        val models = onlineResults.map { it.toModel() }
        models.forEach { onlineItems[it.uniqueKey] = it }
        val start = models.firstOrNull { onlineIdOf(it) == t.videoId } ?: t.toModel().also { onlineItems[it.uniqueKey] = it }
        playFrom(models.ifEmpty { listOf(start) }, start)
        if (autoOpenPlayer) showFullAudio = true
    }

    fun playOnlineNext(t: OnlineTrack) {
        val m = t.toModel(); onlineItems[m.uniqueKey] = m
        if (exoPlayer.mediaItemCount == 0) playFrom(listOf(m), m) else { exoPlayer.addMediaItem(exoPlayer.currentMediaItemIndex + 1, toExo(m)); toast("سيُشغَّل بعد الحالي") }
    }

    fun queueOnline(t: OnlineTrack) {
        val m = t.toModel(); onlineItems[m.uniqueKey] = m
        if (exoPlayer.mediaItemCount == 0) playFrom(listOf(m), m) else { exoPlayer.addMediaItem(toExo(m)); toast("أُضيف لنهاية القائمة") }
    }

    fun copyText(text: String, msg: String = "تم النسخ") {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("spiderplay", text))
        toast(msg)
    }

    fun shareLink(id: String) {
        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "https://youtu.be/$id") }
        openIntentHook(Intent.createChooser(i, "مشاركة الرابط"))
    }

    fun shareMedia(m: MediaItemModel) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = if (m.isVideo) "video/*" else "audio/*"
            putExtra(Intent.EXTRA_STREAM, m.uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        openIntentHook(Intent.createChooser(i, "مشاركة"))
    }

    fun clipboardVideoId(): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        return YouTubeAudioEngine.parseVideoId(text)
    }

    // ───── نافذة التحميل ─────
    fun downloadOnline(t: OnlineTrack) = openDownloadSheet(t)

    fun openDownloadSheet(t: OnlineTrack) {
        if (!YouTubeAudioEngine.isOnline(context)) { toast("لا يوجد اتصال بالإنترنت"); return }
        dlSheetTrack = t; dlOptions = null; dlOptionsLoading = true
        viewModelScope.launch {
            dlOptions = runCatching { YouTubeAudioEngine.downloadOptions(t.videoId) }.getOrNull()
            dlOptionsLoading = false
            if (dlOptions == null) toast("تعذر جلب الصيغ المتاحة — حاول لاحقاً")
        }
    }

    fun openSheetForId(id: String) {
        if (!YouTubeAudioEngine.isOnline(context)) { toast("لا يوجد اتصال بالإنترنت"); return }
        viewModelScope.launch {
            val t = YouTubeAudioEngine.trackFromId(id)
            if (t == null) toast("تعذر قراءة هذا الرابط") else {
                onlineResults = listOf(t) + onlineResults.filter { it.videoId != id }
                openDownloadSheet(t)
            }
        }
    }

    fun downloadWithOption(opt: DlOption) {
        val t = dlSheetTrack ?: return
        dlSheetTrack = null
        prefs.setString("yt_last_fmt", if (opt.isVideo) "v" else "a")
        enqueueDownload(t, opt)
    }

    private fun isMetered(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        return cm.isActiveNetworkMetered
    }

    /** تحميل بالتتابع (واحد في كل مرة) مع إمكانية الإلغاء. التقدم 0 = في الانتظار. */
    fun enqueueDownload(t: OnlineTrack, opt: DlOption) {
        if (downloadProgress.containsKey(t.videoId)) { toast("هذا المقطع قيد التحميل"); return }
        if (wifiOnly && isMetered()) { toast("التحميل عبر Wi-Fi فقط مفعّل في الإعدادات"); return }
        downloadProgress = downloadProgress + (t.videoId to 0f)
        val job = viewModelScope.launch {
            dlMutex.withLock {
                val r = YouTubeAudioEngine.downloadOption(context, t, opt) { p -> downloadProgress = downloadProgress + (t.videoId to p.coerceAtLeast(0.02f)) }
                r.onSuccess { res ->
                    rawMedia = loadDeviceMedia(context)
                    if (!opt.isVideo) {
                        val saved = rawMedia.firstOrNull { !it.isVideo && it.uri == res.uri }
                        if (saved != null) {
                            prefs.setMetaOverride(saved.uniqueKey, MetaOverride(t.title, t.channel, res.coverPath))
                            metaOverrides = prefs.getMetaOverrides()
                        }
                    }
                    downloadedIds = downloadedIds + t.videoId
                    prefs.setString("yt_downloaded", downloadedIds.joinToString("|"))
                    toast(if (opt.isVideo) "تم تحميل الفيديو ✓ — في Movies/SpiderPlay" else "تم تحميل الصوت ✓ — في Music/SpiderPlay")
                }.onFailure { if (it !is kotlinx.coroutines.CancellationException) toast("⚠️ تعذر التحميل: ${it.message ?: "خطأ غير معروف"}") }
            }
            downloadProgress = downloadProgress - t.videoId
            downloadJobs.remove(t.videoId)
        }
        downloadJobs[t.videoId] = job
    }

    fun cancelDownload(id: String) {
        downloadJobs[id]?.cancel(); downloadJobs.remove(id)
        downloadProgress = downloadProgress - id
        toast("أُلغي التحميل")
    }

    /** تحميل المقطع الأونلاين الجاري تشغيله (زر داخل المشغل). */
    fun downloadCurrentOnline() {
        val m = currentItem ?: return
        val id = onlineIdOf(m) ?: return
        openDownloadSheet(OnlineTrack(id, m.title, m.subtitle, formatDuration(m.durationMs), m.durationMs, m.albumArtUri?.toString() ?: "https://i.ytimg.com/vi/$id/mqdefault.jpg"))
    }

    fun setStreamQuality(ord: Int) {
        streamQualityOrd = ord.coerceIn(0, 2)
        YouTubeAudioEngine.quality = StreamQuality.entries[streamQualityOrd]
        prefs.setInt("yt_quality", streamQualityOrd)
    }

    fun refreshCacheSize() { viewModelScope.launch { cacheMb = withContext(Dispatchers.IO) { YouTubeAudioEngine.cacheSizeMb(context) } } }

    fun clearStreamCache() {
        viewModelScope.launch { withContext(Dispatchers.IO) { YouTubeAudioEngine.clearCache(context) }; cacheMb = 0L; toast("تم مسح الكاش المؤقت") }
    }

    // ───── شورتس ─────
    fun openShorts(start: MediaItemModel? = null) {
        val list = visibleMedia.filter { it.isShort }
        if (list.isEmpty()) { toast("لا توجد فيديوهات طولية قصيرة بعد"); return }
        playFrom(list, start ?: list.first())
        exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
        showVideoOverlay = false; showFullAudio = false; showShorts = true
    }

    fun closeShorts() {
        exoPlayer.pause()
        exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
        exoPlayer.volume = 1f
        showShorts = false
    }

    fun updateBarButtons(ids: List<String>) {
        barButtons = ids.take(4)
        prefs.setString("bar_buttons", barButtons.joinToString(","))
    }

    // ───── القوائم والخزنة ─────
    fun savePlaylists(m: Map<String, List<String>>) { playlists = m; prefs.savePlaylists(m) }

    fun addToPlaylist(name: String, items: List<MediaItemModel>) {
        if (isSmartPlaylist(name)) { toast("القوائم الذكية تُحدَّث تلقائياً"); return }
        val cur = playlists[name].orEmpty()
        val add = items.map { it.uniqueKey }.filter { !cur.contains(it) }
        savePlaylists(LinkedHashMap(playlists).also { it[name] = cur + add })
        toast("أُضيف ${add.size} إلى «$name»")
    }

    /** حفظ قائمة الانتظار الحالية كقائمة تشغيل دائمة. */
    fun saveQueueAsPlaylist(name: String) {
        val keys = List(exoPlayer.mediaItemCount) { exoPlayer.getMediaItemAt(it).mediaId }.filter { it.isNotBlank() }
        if (keys.isEmpty() || name.isBlank()) return
        savePlaylists(LinkedHashMap(playlists).also { it[name.trim()] = keys })
        toast("حُفظت القائمة «${name.trim()}» (${keys.size})")
    }

    fun requireVault(then: () -> Unit) {
        if (prefs.getVaultPin() == null) { vaultContinuation = then; showVaultPin = true } else then()
    }

    /** فتح مجلد: إن كان مقفلاً بالـ PIN نطلب الرمز أولاً. */
    fun openFolder(name: String?, dirOf: (String) -> String?) {
        if (name == null) { selectedFolder = null; return }
        val dir = dirOf(name)
        if (dir != null && lockedFolders.contains(dir) && !unlockedFolders.contains(dir)) {
            vaultContinuation = { unlockedFolders = unlockedFolders + dir; selectedFolder = name }
            showVaultPin = true
        } else selectedFolder = name
    }

    // ───── الصوت والأوامر الصوتية ─────
    fun handleVoiceResult(text: String) {
        val t = text.trim()
        if (voiceForDrive) {
            val low = t.lowercase()
            when {
                low.contains("التالي") || low.contains("next") -> { playAdjacent(1); return }
                low.contains("السابق") || low.contains("previous") || low.contains("back") -> { playAdjacent(-1); return }
                low.contains("إيقاف") || low.contains("وقف") || low.contains("pause") || low.contains("stop") -> { exoPlayer.pause(); return }
                low.contains("شغل المفضلة") || low.contains("المفضلة") || low.contains("favorites") -> {
                    val fav = visibleMedia.filter { favorites.contains(it.uniqueKey) }
                    if (fav.isNotEmpty()) playFrom(fav, fav.first()) else toast("لا توجد مفضلات")
                    return
                }
            }
            val match = visibleMedia.firstOrNull { it.title.contains(t, true) || it.subtitle.contains(t, true) }
            if (match != null) { playFrom(visibleMedia.filter { !it.isVideo }.ifEmpty { listOf(match) }, match, forceMv = false); toast("تشغيل: ${match.title}") }
            else toast("لم أجد «$t»")
        } else { searchInput = t; tab = LibTab.ALL }
    }

    fun handleShortcut(shortcut: String?, consumed: () -> Unit) {
        when (shortcut) {
            null -> return
            "favorites" -> { tab = LibTab.FAVORITES; consumed() }
            "music" -> { tab = LibTab.MUSIC; consumed() }
            "last" -> if (allMedia.isNotEmpty()) {
                val last = historyKeys.firstNotNullOfOrNull { byKey[it] }
                if (last != null) playFrom(visibleMedia.ifEmpty { listOf(last) }, last)
                consumed()
            }
            else -> consumed()
        }
    }
}
