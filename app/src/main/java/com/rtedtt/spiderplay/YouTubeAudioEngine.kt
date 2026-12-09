package com.rtedtt.spiderplay

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/** نتيجة بحث أونلاين. */
data class OnlineTrack(
    val videoId: String,
    val title: String,
    val channel: String,
    val durationText: String,
    val durationMs: Long,
    val thumbnailUrl: String,
    val isShort: Boolean = false
) {
    /** نموذج وسائط يمكن تشغيله في المشغل: الرابط الفعلي يُحلّ لحظة التشغيل (ويتجدد تلقائياً عند انتهاء صلاحيته). */
    fun toModel(): MediaItemModel = MediaItemModel(
        id = -(videoId.hashCode().toLong().let { if (it == Long.MIN_VALUE) 1L else kotlin.math.abs(it) } + 1L),
        uri = Uri.parse("spiderolx://$videoId"),
        title = title, subtitle = channel, durationMs = durationMs, sizeBytes = 0L,
        folderName = "أونلاين", isVideo = false, albumArtUri = Uri.parse(thumbnailUrl),
        dateAdded = System.currentTimeMillis() / 1000L, path = "", mime = "audio/mp4"
    )
}

enum class StreamQuality(val label: String, val kbps: Int) {
    SAVER("توفير البيانات (~64 kbps)", 64),
    BALANCED("متوازن (~128 kbps)", 128),
    BEST("أعلى جودة صوتية متاحة", 192)
}

/** فلاتر البحث المفتوح. */
enum class SearchFilter(val params: String) { ALL("EgIQAQ=="), SHORTS("EgIYAQ==") }

/** صيغة واحدة من يوتيوب (صوت أو فيديو أو مدمجة). */
data class AudioFormatInfo(
    val url: String, val mime: String, val bitrate: Int, val contentLength: Long,
    val height: Int = 0, val muxed: Boolean = false, val codecs: String = ""
) {
    val isAudio get() = mime.startsWith("audio/")
    val isVideo get() = mime.startsWith("video/")
}

data class ResolvedStream(
    val url: String, val mime: String, val bitrate: Int, val contentLength: Long,
    val expiresAt: Long, val userAgent: String
)

data class DownloadResult(val uri: Uri, val coverPath: String?)
data class SearchPage(val tracks: List<OnlineTrack>, val next: String?)

/** خيار تنزيل بحجمه الحقيقي. */
data class DlOption(
    val id: String, val label: String, val sizeBytes: Long, val isVideo: Boolean,
    val height: Int = 0, val bitrate: Int = 0, val mime: String = ""
) {
    val sizeText: String get() = if (sizeBytes <= 0) "—" else String.format(java.util.Locale.US, "%.1f MB", sizeBytes / 1048576.0)
}

data class DownloadOptions(
    val quickAudio: List<DlOption>, val quickVideo: List<DlOption>,
    val allAudio: List<DlOption>, val allVideo: List<DlOption>
)

/**
 * محرك الأونلاين (Kotlin خالص + OkHttp): بحث InnerTube مع تصفح لا نهائي، عدة عملاء احتياطيين
 * (ANDROID_VR ← IOS ← ANDROID ← Piped)، بث صوت فقط بكاش LRU، وتحميل صوت/فيديو مع دمج MediaMuxer.
 * ملاحظة: واجهات يوتيوب غير الرسمية تتغير باستمرار، لذلك تعدد المصادر وإعادة المحاولة التلقائية.
 */
object YouTubeAudioEngine {
    private const val WEB_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val ANDROID_KEY = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w"
    const val ANDROID_UA = "com.google.android.youtube/19.09.37 (Linux; U; Android 11) gzip"
    private const val VR_UA = "com.google.android.apps.youtube.vr.oculus/1.57.29 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val IOS_UA = "com.google.ios.youtube/19.09.3 (iPhone14,3; U; CPU iOS 15_6 like Mac OS X)"
    private val PIPED = listOf("https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de", "https://pipedapi.r4fo.com")
    private val JSON = "application/json; charset=utf-8".toMediaType()

    @Volatile var quality: StreamQuality = StreamQuality.BALANCED

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS)
        .followRedirects(true).build()

    private class Cached(val formats: List<AudioFormatInfo>, val expiresAt: Long, val ua: String, val title: String, val author: String, val lengthSec: Long)
    private val streamCache = HashMap<String, Cached>()

    fun isOnline(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun invalidate(videoId: String) { synchronized(streamCache) { streamCache.remove(videoId) } }

    /** يستخرج معرّف الفيديو من أي رابط يوتيوب (watch / youtu.be / shorts / embed). */
    fun parseVideoId(text: String): String? {
        val t = text.trim()
        val re = Regex("""(?:youtu\.be/|youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|embed/|live/)|music\.youtube\.com/watch\?(?:.*&)?v=)([A-Za-z0-9_-]{11})""")
        return re.find(t)?.groupValues?.get(1)
    }

    // ───────── البحث المفتوح مع التصفح اللانهائي ─────────
    suspend fun search(query: String, filter: SearchFilter = SearchFilter.ALL, continuation: String? = null): SearchPage =
        withContext(Dispatchers.IO) {
            val primary = runCatching { searchInnerTube(query, filter, continuation) }.getOrNull()
            if (primary != null && primary.tracks.isNotEmpty()) primary
            else if (continuation == null) SearchPage(runCatching { searchPiped(query) }.getOrDefault(emptyList()), null)
            else SearchPage(emptyList(), null)
        }

    private fun parseItems(arr: JSONArray): SearchPage {
        val out = ArrayList<OnlineTrack>()
        var next: String? = null
        for (i in 0 until arr.length()) {
            val el = arr.optJSONObject(i) ?: continue
            el.optJSONObject("continuationItemRenderer")?.let {
                next = it.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")?.optString("token")
            }
            val items = el.optJSONObject("itemSectionRenderer")?.optJSONArray("contents") ?: continue
            for (j in 0 until items.length()) {
                val o = items.optJSONObject(j) ?: continue
                val v = o.optJSONObject("videoRenderer")
                if (v != null) {
                    val id = v.optString("videoId")
                    val title = v.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
                    val channel = v.optJSONObject("ownerText")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
                    val len = v.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
                    if (id.isBlank() || title.isBlank() || len.isBlank()) continue   // تخطي البث المباشر
                    val ms = parseDuration(len)
                    out.add(OnlineTrack(id, title, channel, len, ms, "https://i.ytimg.com/vi/$id/mqdefault.jpg", ms in 1..61_000L))
                    continue
                }
                val r = o.optJSONObject("reelItemRenderer")
                if (r != null) {
                    val id = r.optString("videoId")
                    val title = r.optJSONObject("headline")?.optString("simpleText").orEmpty()
                    if (id.isNotBlank() && title.isNotBlank()) out.add(OnlineTrack(id, title, "Shorts", "قصير", 30_000L, "https://i.ytimg.com/vi/$id/hqdefault.jpg", true))
                }
            }
        }
        return SearchPage(out, next)
    }

    private fun searchInnerTube(query: String, filter: SearchFilter, continuation: String?): SearchPage {
        val ctx = JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20240814.00.00").put("hl", "ar").put("gl", "EG"))
        val body = JSONObject().put("context", ctx)
        if (continuation != null) body.put("continuation", continuation)
        else body.put("query", if (filter == SearchFilter.SHORTS) "$query shorts" else query).put("params", filter.params)
        val req = Request.Builder().url("https://www.youtube.com/youtubei/v1/search?key=$WEB_KEY&prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .post(body.toString().toRequestBody(JSON)).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("search ${r.code}")
            val root = JSONObject(r.body?.string() ?: error("empty"))
            val arr: JSONArray = if (continuation == null) {
                root.optJSONObject("contents")?.optJSONObject("twoColumnSearchResultsRenderer")?.optJSONObject("primaryContents")
                    ?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
            } else {
                root.optJSONArray("onResponseReceivedCommands")?.optJSONObject(0)?.optJSONObject("appendContinuationItemsAction")?.optJSONArray("continuationItems")
            } ?: return SearchPage(emptyList(), null)
            return parseItems(arr)
        }
    }

    private fun searchPiped(query: String): List<OnlineTrack> {
        for (base in PIPED) {
            try {
                val req = Request.Builder().url("$base/search?q=${Uri.encode(query)}&filter=videos").build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val items = JSONObject(r.body?.string() ?: return@use).optJSONArray("items") ?: return@use
                    val out = ArrayList<OnlineTrack>()
                    for (i in 0 until items.length()) {
                        val o = items.optJSONObject(i) ?: continue
                        val id = o.optString("url").substringAfter("v=", "")
                        val sec = o.optLong("duration", -1L)
                        if (id.isBlank() || sec <= 0) continue
                        out.add(OnlineTrack(id, o.optString("title"), o.optString("uploaderName"), formatDuration(sec * 1000L), sec * 1000L, "https://i.ytimg.com/vi/$id/mqdefault.jpg", sec <= 61))
                    }
                    if (out.isNotEmpty()) return out
                }
            } catch (_: Exception) { }
        }
        return emptyList()
    }

    private fun parseDuration(t: String): Long {
        val p = t.split(":").mapNotNull { it.trim().toLongOrNull() }
        return when (p.size) { 3 -> (p[0] * 3600 + p[1] * 60 + p[2]) * 1000L; 2 -> (p[0] * 60 + p[1]) * 1000L; else -> 0L }
    }

    // ───────── استخراج الصيغ (عدة عملاء) ─────────
    private class ClientSpec(val name: String, val version: String, val ua: String, val id: String, val key: String, val extra: JSONObject.() -> Unit)

    private val clients = listOf(
        ClientSpec("ANDROID_VR", "1.57.29", VR_UA, "28", ANDROID_KEY) { put("androidSdkVersion", 32).put("deviceMake", "Oculus").put("deviceModel", "Quest 3").put("osName", "Android").put("osVersion", "12L") },
        ClientSpec("IOS", "19.09.3", IOS_UA, "5", WEB_KEY) { put("deviceModel", "iPhone14,3").put("osName", "iPhone").put("osVersion", "15.6.0.19G71") },
        ClientSpec("ANDROID", "19.09.37", ANDROID_UA, "3", ANDROID_KEY) { put("androidSdkVersion", 30).put("osName", "Android").put("osVersion", "11") }
    )

    private fun playerRequest(videoId: String, c: ClientSpec): Cached {
        val client = JSONObject().put("clientName", c.name).put("clientVersion", c.version).put("hl", "en").put("gl", "US")
        c.extra(client)
        val body = JSONObject().put("context", JSONObject().put("client", client)).put("videoId", videoId)
            .put("contentCheckOk", true).put("racyCheckOk", true)
        val req = Request.Builder().url("https://www.youtube.com/youtubei/v1/player?key=${c.key}&prettyPrint=false")
            .header("User-Agent", c.ua).header("X-YouTube-Client-Name", c.id).header("X-YouTube-Client-Version", c.version)
            .post(body.toString().toRequestBody(JSON)).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("player ${r.code}")
            val root = JSONObject(r.body?.string() ?: error("empty"))
            val sd = root.optJSONObject("streamingData") ?: error("no streaming data")
            val list = ArrayList<AudioFormatInfo>()
            fun add(arr: JSONArray?, muxed: Boolean) {
                if (arr == null) return
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val url = f.optString("url")
                    if (url.isBlank()) continue   // الصيغ المشفّرة بـ signatureCipher تُتخطى
                    val full = f.optString("mimeType")
                    list.add(AudioFormatInfo(
                        url, full.substringBefore(";"), f.optInt("averageBitrate", f.optInt("bitrate")),
                        f.optString("contentLength", "0").toLongOrNull() ?: 0L, f.optInt("height", 0), muxed,
                        full.substringAfter("codecs=\"", "").substringBefore("\"")
                    ))
                }
            }
            add(sd.optJSONArray("adaptiveFormats"), false)
            add(sd.optJSONArray("formats"), true)
            if (list.none { it.isAudio }) error("no audio")
            val vd = root.optJSONObject("videoDetails")
            val expire = runCatching { Uri.parse(list.first().url).getQueryParameter("expire")?.toLong()?.times(1000L) }.getOrNull()
            return Cached(
                list, (expire ?: (System.currentTimeMillis() + 3 * 3600_000L)) - 90_000L, c.ua,
                vd?.optString("title").orEmpty(), vd?.optString("author").orEmpty(), vd?.optString("lengthSeconds", "0")?.toLongOrNull() ?: 0L
            )
        }
    }

    private fun pipedStreams(videoId: String): Cached {
        for (base in PIPED) {
            try {
                val req = Request.Builder().url("$base/streams/$videoId").build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val root = JSONObject(r.body?.string() ?: return@use)
                    val list = ArrayList<AudioFormatInfo>()
                    fun add(arr: JSONArray?, audio: Boolean) {
                        if (arr == null) return
                        for (i in 0 until arr.length()) {
                            val f = arr.optJSONObject(i) ?: continue
                            val url = f.optString("url")
                            if (url.isBlank() || (!audio && f.optBoolean("videoOnly", false).not())) { if (url.isBlank()) continue }
                            val mime = f.optString("mimeType", if (audio) "audio/mp4" else "video/mp4").substringBefore(";")
                            list.add(AudioFormatInfo(url, mime, f.optInt("bitrate"), f.optLong("contentLength", 0L), f.optInt("height", 0), false))
                        }
                    }
                    add(root.optJSONArray("audioStreams"), true)
                    add(root.optJSONArray("videoStreams"), false)
                    if (list.any { it.isAudio }) return Cached(list, System.currentTimeMillis() + 2 * 3600_000L, ANDROID_UA, root.optString("title"), root.optString("uploader"), root.optLong("duration", 0L))
                }
            } catch (_: Exception) { }
        }
        error("piped failed")
    }

    private fun formatsFor(videoId: String): Cached {
        synchronized(streamCache) { streamCache[videoId]?.let { if (it.expiresAt > System.currentTimeMillis()) return it } }
        var res: Cached? = null
        val attempts = clients.map { c -> { playerRequest(videoId, c) } } + listOf({ pipedStreams(videoId) })
        for (a in attempts) { res = runCatching { a() }.getOrNull(); if (res != null) break }
        val r = res ?: error("تعذر الحصول على رابط الصوت")
        synchronized(streamCache) { streamCache[videoId] = r }
        return r
    }

    /** اختيار مسار الصوت حسب الجودة. [preferMp4] للتحميل (m4a). */
    fun resolveSync(videoId: String, q: StreamQuality = quality, preferMp4: Boolean = false): ResolvedStream {
        val c = formatsFor(videoId)
        val audio = c.formats.filter { it.isAudio }
        val mp4 = audio.filter { it.mime == "audio/mp4" }
        val pool = if (preferMp4 && mp4.isNotEmpty()) mp4 else audio
        val sorted = pool.sortedBy { it.bitrate }
        val pick = when (q) {
            StreamQuality.SAVER -> sorted.lastOrNull { it.bitrate <= 80_000 } ?: sorted.first()
            StreamQuality.BALANCED -> sorted.minByOrNull { kotlin.math.abs(it.bitrate - 128_000) } ?: sorted.last()
            StreamQuality.BEST -> sorted.last()
        }
        return ResolvedStream(pick.url, pick.mime, pick.bitrate, pick.contentLength, c.expiresAt, c.ua)
    }

    suspend fun resolveAudioStream(videoId: String, q: StreamQuality = quality): ResolvedStream =
        withContext(Dispatchers.IO) { resolveSync(videoId, q) }

    /** معلومات مقطع من معرّفه (للصق الروابط واكتشاف روابط WebView). */
    suspend fun trackFromId(videoId: String): OnlineTrack? = withContext(Dispatchers.IO) {
        runCatching {
            val c = formatsFor(videoId)
            OnlineTrack(videoId, c.title.ifBlank { videoId }, c.author, formatDuration(c.lengthSec * 1000L), c.lengthSec * 1000L,
                "https://i.ytimg.com/vi/$videoId/mqdefault.jpg", c.lengthSec in 1..61)
        }.getOrNull()
    }

    // ───────── خيارات التنزيل بالأحجام الحقيقية ─────────
    suspend fun downloadOptions(videoId: String): DownloadOptions = withContext(Dispatchers.IO) {
        val c = formatsFor(videoId)
        val secs = c.lengthSec.coerceAtLeast(1L)
        fun sizeOf(f: AudioFormatInfo) = if (f.contentLength > 0) f.contentLength else f.bitrate.toLong() * secs / 8
        val audioMp4 = c.formats.filter { it.mime == "audio/mp4" }.sortedBy { it.bitrate }
        val audioWebm = c.formats.filter { it.mime == "audio/webm" }.sortedBy { it.bitrate }
        val bestAudio = audioMp4.minByOrNull { kotlin.math.abs(it.bitrate - 128_000) } ?: audioMp4.lastOrNull()
        val allAudio = (audioMp4.map { f -> DlOption("a:${f.url.hashCode()}:${f.bitrate}", "M4A (${f.bitrate / 1000}K)", sizeOf(f), false, 0, f.bitrate, f.mime) } +
            audioWebm.map { f -> DlOption("a:${f.url.hashCode()}:${f.bitrate}", "WEBM/Opus (${f.bitrate / 1000}K)", sizeOf(f), false, 0, f.bitrate, f.mime) })
        val quickA = ArrayList<DlOption>()
        audioMp4.minByOrNull { kotlin.math.abs(it.bitrate - 128_000) }?.let { f -> quickA.add(DlOption("a:${f.url.hashCode()}:${f.bitrate}", "سريع M4A (${f.bitrate / 1000}K)", sizeOf(f), false, 0, f.bitrate, f.mime)) }
        audioMp4.lastOrNull()?.let { f -> if (quickA.none { it.bitrate == f.bitrate }) quickA.add(DlOption("a:${f.url.hashCode()}:${f.bitrate}", "جودة عالية M4A (${f.bitrate / 1000}K)", sizeOf(f), false, 0, f.bitrate, f.mime)) }
        // الفيديو: مسارات mp4 فقط (تُدمج مع الصوت) + المدمجة الجاهزة
        val videos = c.formats.filter { it.isVideo && it.mime == "video/mp4" && it.height > 0 }
        val byHeight = videos.groupBy { it.height }.mapValues { (_, l) -> l.maxByOrNull { sizeOf(it) }!! }
        val audioSize = bestAudio?.let { sizeOf(it) } ?: 0L
        val allV = byHeight.toSortedMap().map { (h, f) ->
            DlOption("v:$h", "${h}p", sizeOf(f) + (if (f.muxed) 0L else audioSize), true, h, f.bitrate, f.mime)
        }
        fun quick(h: Int) = allV.filter { it.height == h }
        val quickV = (quick(480).ifEmpty { allV.filter { it.height in 360..480 }.takeLast(1) }.map { it.copy(label = "سريع (${it.height}p)") } +
            quick(720).map { it.copy(label = "جودة عالية (720p)") })
        DownloadOptions(quickA, quickV, allAudio, allV)
    }

// ───────── الكاش + مصدر البيانات ─────────
    @Volatile private var cache: SimpleCache? = null

    @OptIn(UnstableApi::class)
    fun cache(ctx: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(ctx.applicationContext.cacheDir, "yt_stream_cache"),
            LeastRecentlyUsedCacheEvictor(150L * 1024 * 1024),
            StandaloneDatabaseProvider(ctx.applicationContext)
        ).also { cache = it }
    }

    @OptIn(UnstableApi::class)
    fun cacheSizeMb(ctx: Context): Long = runCatching { cache(ctx).cacheSpace / (1024 * 1024) }.getOrDefault(0L)

    @OptIn(UnstableApi::class)
    fun clearCache(ctx: Context) {
        runCatching { val c = cache(ctx); c.keys.toList().forEach { k -> c.removeResource(k) } }
        synchronized(streamCache) { streamCache.clear() }
    }

    /** مصنع مصادر الوسائط: الملفات المحلية مباشرة، وروابط الأونلاين عبر الكاش مع حلّ الرابط لحظة الفتح. */
    @OptIn(UnstableApi::class)
    fun mediaSourceFactory(ctx: Context): MediaSource.Factory {
        val app = ctx.applicationContext
        val http = DefaultHttpDataSource.Factory().setUserAgent(ANDROID_UA).setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000).setReadTimeoutMs(30_000)
        val cached = CacheDataSource.Factory().setCache(cache(app)).setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val local = DefaultDataSource.Factory(app)
        val routing = DataSource.Factory { RoutingDataSource(local.createDataSource(), cached.createDataSource()) }
        val resolving = ResolvingDataSource.Factory(routing, OnlineResolver())
        return DefaultMediaSourceFactory(app).setDataSourceFactory(resolving)
    }

    // ───────── التحميل المباشر (صوت / فيديو مع دمج MediaMuxer) ─────────
    private fun fetchTo(out: OutputStream, f: AudioFormatInfo, videoId: String, ua: String, onBytes: (Long) -> Unit): Long {
        var url = f.url
        var start = 0L
        var total = f.contentLength
        var retries = 0
        val chunk = 1024L * 1024L
        while (total <= 0L || start < total) {
            val req = Request.Builder().url(url).header("User-Agent", ua).header("Range", "bytes=$start-${start + chunk - 1}").build()
            var got = 0L
            http.newCall(req).execute().use { r ->
                if (r.code == 403 || r.code == 410) {
                    if (++retries > 2) error("انتهت صلاحية رابط التحميل")
                    invalidate(videoId)
                    val fresh = formatsFor(videoId).formats.firstOrNull { it.mime == f.mime && it.height == f.height && kotlin.math.abs(it.bitrate - f.bitrate) < 8000 }
                    if (fresh != null) url = fresh.url
                    return@use
                }
                if (!r.isSuccessful && r.code != 206) error("خطأ في التحميل ${r.code}")
                r.header("Content-Range")?.substringAfter('/')?.toLongOrNull()?.let { total = it }
                val b = r.body ?: error("استجابة فارغة")
                b.byteStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); got += n }
                }
                if (r.code == 200 && total <= 0L) total = got
            }
            if (got > 0) { start += got; onBytes(start); if (total in 1..start) break }
        }
        return start
    }

    private fun firstTrack(ex: MediaExtractor, prefix: String): Int {
        for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true) return i
        error("لا يوجد مسار $prefix")
    }

    private fun copyTrack(ex: MediaExtractor, muxer: MediaMuxer, track: Int) {
        val buf = ByteBuffer.allocate(2 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            val size = ex.readSampleData(buf, 0)
            if (size < 0) break
            info.set(0, size, ex.sampleTime, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            muxer.writeSampleData(track, buf, info)
            ex.advance()
        }
    }

    /** دمج مسار الفيديو مع مسار الصوت في ملف mp4 واحد. */
    private fun mux(videoFile: File, audioFile: File, out: File) {
        val ve = MediaExtractor(); val ae = MediaExtractor()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            ve.setDataSource(videoFile.absolutePath); ae.setDataSource(audioFile.absolutePath)
            val vi = firstTrack(ve, "video/"); val ai = firstTrack(ae, "audio/")
            ve.selectTrack(vi); ae.selectTrack(ai)
            val vt = muxer.addTrack(ve.getTrackFormat(vi)); val at = muxer.addTrack(ae.getTrackFormat(ai))
            muxer.start()
            copyTrack(ve, muxer, vt); copyTrack(ae, muxer, at)
            muxer.stop()
        } finally {
            runCatching { muxer.release() }; ve.release(); ae.release()
        }
    }

    private fun safeName(t: String, fallback: String) = t.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(80).ifBlank { fallback }

    /** ينسخ ملفاً/بثاً إلى MediaStore (صوت أو فيديو) ويعيد الـ Uri. */
    private fun publish(ctx: Context, isVideo: Boolean, fileName: String, mime: String, title: String, artist: String, writer: (OutputStream) -> Unit): Uri {
        val resolver = ctx.contentResolver
        val folder = if (isVideo) "Movies/SpiderPlay" else "Music/SpiderPlay"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.TITLE, title)
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                if (!isVideo) put(MediaStore.Audio.Media.ARTIST, artist)
            }
            val coll = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val uri = resolver.insert(coll, values) ?: error("تعذر إنشاء الملف")
            try {
                (resolver.openOutputStream(uri) ?: error("تعذر فتح الملف للكتابة")).use { writer(it) }
                values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) { runCatching { resolver.delete(uri, null, null) }; throw e }
            return uri
        }
        val base = Environment.getExternalStoragePublicDirectory(if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC)
        val dir = File(base, "SpiderPlay").apply { mkdirs() }
        val f = File(dir, fileName)
        FileOutputStream(f).use { writer(it) }
        MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf(mime), null)
        return Uri.fromFile(f)
    }

    suspend fun downloadOption(ctx: Context, track: OnlineTrack, opt: DlOption, onProgress: (Float) -> Unit): Result<DownloadResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val c = formatsFor(track.videoId)
                val ua = c.ua
                val safe = safeName(track.title, track.videoId)
                val uri: Uri
                if (!opt.isVideo) {
                    val f = c.formats.filter { it.isAudio && it.mime == opt.mime }.minByOrNull { kotlin.math.abs(it.bitrate - opt.bitrate) } ?: error("الصيغة غير متاحة")
                    val ext = if (f.mime.contains("webm")) "webm" else "m4a"
                    val total = (if (f.contentLength > 0) f.contentLength else opt.sizeBytes).coerceAtLeast(1L)
                    uri = publish(ctx, false, "$safe.$ext", if (ext == "webm") "audio/webm" else "audio/mp4", track.title, track.channel) { out ->
                        fetchTo(out, f, track.videoId, ua) { onProgress((it.toFloat() / total).coerceIn(0f, 0.98f)) }
                    }
                } else {
                    val vf = c.formats.filter { it.isVideo && it.mime == "video/mp4" && it.height == opt.height }.maxByOrNull { it.bitrate } ?: error("الجودة غير متاحة")
                    if (vf.muxed) {
                        val total = (if (vf.contentLength > 0) vf.contentLength else opt.sizeBytes).coerceAtLeast(1L)
                        uri = publish(ctx, true, "$safe.mp4", "video/mp4", track.title, track.channel) { out ->
                            fetchTo(out, vf, track.videoId, ua) { onProgress((it.toFloat() / total).coerceIn(0f, 0.98f)) }
                        }
                    } else {
                        val af = c.formats.filter { it.mime == "audio/mp4" }.minByOrNull { kotlin.math.abs(it.bitrate - 128_000) } ?: error("لا يوجد مسار صوت mp4")
                        val tmpV = File(ctx.cacheDir, "dl_${track.videoId}_v.mp4"); val tmpA = File(ctx.cacheDir, "dl_${track.videoId}_a.m4a"); val tmpO = File(ctx.cacheDir, "dl_${track.videoId}_o.mp4")
                        try {
                            val vTotal = (if (vf.contentLength > 0) vf.contentLength else opt.sizeBytes).coerceAtLeast(1L)
                            val aTotal = (if (af.contentLength > 0) af.contentLength else 1L).coerceAtLeast(1L)
                            val sum = (vTotal + aTotal).toFloat()
                            FileOutputStream(tmpV).use { o -> fetchTo(o, vf, track.videoId, ua) { onProgress((it / sum).coerceIn(0f, 0.9f)) } }
                            FileOutputStream(tmpA).use { o -> fetchTo(o, af, track.videoId, ua) { onProgress(((vTotal + it) / sum).coerceIn(0f, 0.9f)) } }
                            mux(tmpV, tmpA, tmpO)
                            onProgress(0.95f)
                            uri = publish(ctx, true, "$safe.mp4", "video/mp4", track.title, track.channel) { out -> tmpO.inputStream().use { it.copyTo(out) } }
                        } finally { tmpV.delete(); tmpA.delete(); tmpO.delete() }
                    }
                }
                val cover = runCatching { saveCover(ctx, track) }.getOrNull()
                onProgress(1f)
                DownloadResult(uri, cover)
            }
        }

    private fun saveCover(ctx: Context, track: OnlineTrack): String? {
        val req = Request.Builder().url("https://i.ytimg.com/vi/${track.videoId}/hqdefault.jpg").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val dir = File(ctx.filesDir, "yt_covers").apply { mkdirs() }
            val f = File(dir, "${track.videoId}.jpg")
            f.outputStream().use { o -> r.body?.byteStream()?.copyTo(o) }
            return f.absolutePath
        }
    }
}

/** يختار مصدراً محلياً أو بعيداً (مع كاش) حسب مخطط الرابط. */
@OptIn(UnstableApi::class)
class RoutingDataSource(private val local: DataSource, private val remote: DataSource) : DataSource {
    private var active: DataSource = local
    override fun addTransferListener(transferListener: TransferListener) {
        local.addTransferListener(transferListener); remote.addTransferListener(transferListener)
    }
    override fun open(dataSpec: DataSpec): Long {
        val s = dataSpec.uri.scheme
        active = if (s == "http" || s == "https") remote else local
        return active.open(dataSpec)
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = active.read(buffer, offset, length)
    override fun getUri(): Uri? = active.uri
    override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders
    override fun close() { active.close() }
}

/** يحوّل spiderolx://VIDEO_ID إلى رابط الصوت الحقيقي (يُستدعى على خيط التحميل، فالحجب مسموح). */
@OptIn(UnstableApi::class)
class OnlineResolver : ResolvingDataSource.Resolver {
    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        if (dataSpec.uri.scheme != "spiderolx") return dataSpec
        val id = dataSpec.uri.schemeSpecificPart.removePrefix("//").trim('/')
        val q = YouTubeAudioEngine.quality
        val s = YouTubeAudioEngine.resolveSync(id, q)
        return dataSpec.buildUpon().setUri(Uri.parse(s.url)).setKey("yt_${id}_${q.name}").build()
    }
}
