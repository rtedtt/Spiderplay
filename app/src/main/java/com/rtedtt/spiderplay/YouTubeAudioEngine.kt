package com.rtedtt.spiderplay

import android.content.ContentValues
import android.content.Context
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
import java.util.concurrent.TimeUnit

/** نتيجة بحث أونلاين. */
data class OnlineTrack(
    val videoId: String,
    val title: String,
    val channel: String,
    val durationText: String,
    val durationMs: Long,
    val thumbnailUrl: String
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

data class AudioFormatInfo(val url: String, val mime: String, val bitrate: Int, val contentLength: Long)

data class ResolvedStream(
    val url: String, val mime: String, val bitrate: Int, val contentLength: Long,
    val expiresAt: Long, val userAgent: String
)

data class DownloadResult(val uri: Uri, val coverPath: String?)

/**
 * محرك الصوت الأونلاين (Kotlin خالص + OkHttp):
 * بحث InnerTube → مسارات صوت فقط (بدون فيديو لتوفير الباقة) → بث مع كاش LRU → تحميل إلى Music/SpiderPlay_Downloads.
 * ملاحظة: واجهات يوتيوب غير الرسمية تتغير باستمرار، لذلك يوجد احتياطي Piped وإعادة محاولة تلقائية.
 */
object YouTubeAudioEngine {
    private const val WEB_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val ANDROID_KEY = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w"
    const val ANDROID_UA = "com.google.android.youtube/19.09.37 (Linux; U; Android 11) gzip"
    private const val IOS_UA = "com.google.ios.youtube/19.09.3 (iPhone14,3; U; CPU iOS 15_6 like Mac OS X)"
    private val PIPED = listOf("https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de", "https://pipedapi.r4fo.com")
    private val JSON = "application/json; charset=utf-8".toMediaType()

    @Volatile var quality: StreamQuality = StreamQuality.BALANCED

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS)
        .followRedirects(true).build()

    private class Cached(val formats: List<AudioFormatInfo>, val expiresAt: Long, val ua: String)
    private val streamCache = HashMap<String, Cached>()

    fun isOnline(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun invalidate(videoId: String) { synchronized(streamCache) { streamCache.remove(videoId) } }

    // ───────── البحث ─────────
    suspend fun searchTracks(query: String): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val primary = runCatching { searchInnerTube(query) }.getOrDefault(emptyList())
        if (primary.isNotEmpty()) primary else runCatching { searchPiped(query) }.getOrDefault(emptyList())
    }

    private fun searchInnerTube(query: String): List<OnlineTrack> {
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", "WEB").put("clientVersion", "2.20240814.00.00").put("hl", "ar").put("gl", "EG")))
            .put("query", query).put("params", "EgIQAQ==")
        val req = Request.Builder().url("https://www.youtube.com/youtubei/v1/search?key=$WEB_KEY&prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .post(body.toString().toRequestBody(JSON)).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("search ${r.code}")
            val root = JSONObject(r.body?.string() ?: return emptyList())
            val sections = root.optJSONObject("contents")?.optJSONObject("twoColumnSearchResultsRenderer")
                ?.optJSONObject("primaryContents")?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
                ?: return emptyList()
            val out = ArrayList<OnlineTrack>()
            for (i in 0 until sections.length()) {
                val items = sections.optJSONObject(i)?.optJSONObject("itemSectionRenderer")?.optJSONArray("contents") ?: continue
                for (j in 0 until items.length()) {
                    val v = items.optJSONObject(j)?.optJSONObject("videoRenderer") ?: continue
                    val id = v.optString("videoId")
                    val title = v.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
                    val channel = v.optJSONObject("ownerText")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
                    val lenText = v.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
                    if (id.isBlank() || title.isBlank() || lenText.isBlank()) continue   // تخطي البث المباشر
                    out.add(OnlineTrack(id, title, channel, lenText, parseDuration(lenText), "https://i.ytimg.com/vi/$id/mqdefault.jpg"))
                }
            }
            return out
        }
    }

    private fun searchPiped(query: String): List<OnlineTrack> {
        for (base in PIPED) {
            try {
                val req = Request.Builder().url("$base/search?q=${Uri.encode(query)}&filter=music_songs").build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val items = JSONObject(r.body?.string() ?: return@use).optJSONArray("items") ?: return@use
                    val out = ArrayList<OnlineTrack>()
                    for (i in 0 until items.length()) {
                        val o = items.optJSONObject(i) ?: continue
                        val id = o.optString("url").substringAfter("v=", "")
                        val sec = o.optLong("duration", -1L)
                        if (id.isBlank() || sec <= 0) continue
                        out.add(OnlineTrack(id, o.optString("title"), o.optString("uploaderName"), formatDuration(sec * 1000L), sec * 1000L, "https://i.ytimg.com/vi/$id/mqdefault.jpg"))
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

    // ───────── استخراج مسار الصوت فقط ─────────
    private fun playerRequest(videoId: String, android: Boolean): Pair<List<AudioFormatInfo>, String> {
        val client = if (android) JSONObject().put("clientName", "ANDROID").put("clientVersion", "19.09.37")
            .put("androidSdkVersion", 30).put("osName", "Android").put("osVersion", "11")
        else JSONObject().put("clientName", "IOS").put("clientVersion", "19.09.3").put("deviceModel", "iPhone14,3")
            .put("osName", "iPhone").put("osVersion", "15.6.0.19G71")
        client.put("hl", "en").put("gl", "US")
        val ua = if (android) ANDROID_UA else IOS_UA
        val body = JSONObject().put("context", JSONObject().put("client", client)).put("videoId", videoId)
            .put("contentCheckOk", true).put("racyCheckOk", true)
        val req = Request.Builder().url("https://www.youtube.com/youtubei/v1/player?key=${if (android) ANDROID_KEY else WEB_KEY}&prettyPrint=false")
            .header("User-Agent", ua).header("X-YouTube-Client-Name", if (android) "3" else "5")
            .header("X-YouTube-Client-Version", if (android) "19.09.37" else "19.09.3")
            .post(body.toString().toRequestBody(JSON)).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("player ${r.code}")
            val root = JSONObject(r.body?.string() ?: error("empty"))
            val arr: JSONArray = root.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats") ?: error("no formats")
            val list = ArrayList<AudioFormatInfo>()
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType")
                val url = f.optString("url")
                if (!mime.startsWith("audio/") || url.isBlank()) continue   // مسارات الصوت فقط وبرابط مباشر
                list.add(AudioFormatInfo(url, mime.substringBefore(";"), f.optInt("averageBitrate", f.optInt("bitrate")), f.optString("contentLength", "0").toLongOrNull() ?: 0L))
            }
            if (list.isEmpty()) error("no audio")
            return list to ua
        }
    }

    private fun pipedStreams(videoId: String): Pair<List<AudioFormatInfo>, String> {
        for (base in PIPED) {
            try {
                val req = Request.Builder().url("$base/streams/$videoId").build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val arr = JSONObject(r.body?.string() ?: return@use).optJSONArray("audioStreams") ?: return@use
                    val list = ArrayList<AudioFormatInfo>()
                    for (i in 0 until arr.length()) {
                        val f = arr.optJSONObject(i) ?: continue
                        val url = f.optString("url")
                        if (url.isBlank()) continue
                        list.add(AudioFormatInfo(url, f.optString("mimeType", "audio/mp4").substringBefore(";"), f.optInt("bitrate"), f.optLong("contentLength", 0L)))
                    }
                    if (list.isNotEmpty()) return list to ANDROID_UA
                }
            } catch (_: Exception) { }
        }
        error("piped failed")
    }

    private fun formatsFor(videoId: String): Cached {
        synchronized(streamCache) {
            streamCache[videoId]?.let { if (it.expiresAt > System.currentTimeMillis()) return it }
        }
        var res: Pair<List<AudioFormatInfo>, String>? = null
        for (attempt in listOf<() -> Pair<List<AudioFormatInfo>, String>>(
            { playerRequest(videoId, true) }, { playerRequest(videoId, false) }, { pipedStreams(videoId) }
        )) {
            res = runCatching { attempt() }.getOrNull()
            if (res != null) break
        }
        val r = res ?: error("تعذر الحصول على رابط الصوت")
        val expire = runCatching { Uri.parse(r.first.first().url).getQueryParameter("expire")?.toLong()?.times(1000L) }.getOrNull()
        val c = Cached(r.first, (expire ?: (System.currentTimeMillis() + 3 * 3600_000L)) - 90_000L, r.second)
        synchronized(streamCache) { streamCache[videoId] = c }
        return c
    }

    /** اختيار الصيغة حسب الجودة. [preferMp4] للتحميل (m4a) لأنه الأوسع توافقاً. */
    fun resolveSync(videoId: String, q: StreamQuality = quality, preferMp4: Boolean = false): ResolvedStream {
        val c = formatsFor(videoId)
        val mp4 = c.formats.filter { it.mime == "audio/mp4" }
        val pool = if (preferMp4 && mp4.isNotEmpty()) mp4 else c.formats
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

    // ───────── التحميل المباشر ─────────
    suspend fun downloadTrack(ctx: Context, track: OnlineTrack, onProgress: (Float) -> Unit): Result<DownloadResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                var stream = resolveSync(track.videoId, quality, preferMp4 = true)
                val ext = if (stream.mime.contains("webm")) "webm" else "m4a"
                val mime = if (ext == "webm") "audio/webm" else "audio/mp4"
                val safe = track.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(80).ifBlank { track.videoId }
                val fileName = "$safe.$ext"
                val resolver = ctx.contentResolver
                var savedUri: Uri
                var out: OutputStream
                var legacyFile: File? = null
                var values: ContentValues? = null
                if (Build.VERSION.SDK_INT >= 29) {
                    values = ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Audio.Media.MIME_TYPE, mime)
                        put(MediaStore.Audio.Media.TITLE, track.title)
                        put(MediaStore.Audio.Media.ARTIST, track.channel)
                        put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/SpiderPlay_Downloads")
                        put(MediaStore.Audio.Media.IS_PENDING, 1)
                    }
                    savedUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: error("تعذر إنشاء الملف")
                    out = resolver.openOutputStream(savedUri) ?: error("تعذر فتح الملف للكتابة")
                } else {
                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "SpiderPlay_Downloads").apply { mkdirs() }
                    legacyFile = File(dir, fileName)
                    out = FileOutputStream(legacyFile)
                    savedUri = Uri.fromFile(legacyFile)
                }
                try {
                    out.use { o ->
                        val chunk = 1024L * 1024L
                        var start = 0L
                        var retries = 0
                        var total = stream.contentLength
                        while (total <= 0L || start < total) {
                            val end = start + chunk - 1
                            val req = Request.Builder().url(stream.url).header("User-Agent", stream.userAgent)
                                .header("Range", "bytes=$start-$end").build()
                            var got = 0L
                            http.newCall(req).execute().use { r ->
                                if (r.code == 403 || r.code == 410) {   // انتهت صلاحية الرابط: أعد الجلب مرة واحدة
                                    if (++retries > 2) error("انتهت صلاحية رابط التحميل")
                                    invalidate(track.videoId)
                                    stream = resolveSync(track.videoId, quality, preferMp4 = true)
                                    return@use
                                }
                                if (!r.isSuccessful && r.code != 206) error("خطأ في التحميل ${r.code}")
                                r.header("Content-Range")?.substringAfter('/')?.toLongOrNull()?.let { total = it }
                                val b = r.body ?: error("استجابة فارغة")
                                b.byteStream().use { input ->
                                    val buf = ByteArray(16 * 1024)
                                    while (true) {
                                        val n = input.read(buf)
                                        if (n < 0) break
                                        o.write(buf, 0, n); got += n
                                    }
                                }
                                if (r.code == 200 && total <= 0L) total = got   // السيرفر تجاهل Range وأرسل الملف كاملاً
                            }
                            if (got > 0) {
                                start += got
                                if (total > 0) onProgress((start.toFloat() / total).coerceIn(0f, 1f))
                                if (total in 1..start) break
                            }
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 29) {
                        values!!.clear(); values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                        resolver.update(savedUri, values, null, null)
                    } else {
                        MediaScannerConnection.scanFile(ctx, arrayOf(legacyFile!!.absolutePath), arrayOf(mime), null)
                    }
                } catch (e: Exception) {
                    runCatching { if (Build.VERSION.SDK_INT >= 29) resolver.delete(savedUri, null, null) else legacyFile?.delete() }
                    throw e
                }
                val cover = runCatching { saveCover(ctx, track) }.getOrNull()
                onProgress(1f)
                DownloadResult(savedUri, cover)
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
