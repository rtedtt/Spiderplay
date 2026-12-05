package com.rtedtt.spiderplay

import android.app.Application
import android.content.ContentUris
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.DataSource
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.memory.MemoryCache
import coil.request.Options
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

// ───────────────────────── Application + Coil singleton ─────────────────────────

class SpiderApp : Application(), ImageLoaderFactory {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun newImageLoader(): ImageLoader {
        val limited: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(2)
        val app = this
        return ImageLoader.Builder(app)
            .memoryCache { MemoryCache.Builder(app).maxSizePercent(0.20).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(app.cacheDir.resolve("spider_thumbs"))
                    .maxSizeBytes(150L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .crossfade(false)
            .respectCacheHeaders(false)
            .fetcherDispatcher(limited)
            .decoderDispatcher(limited)
            .components {
                add(MediaStoreVideoThumbFetcher.Factory(app))
                add(VideoFrameDecoder.Factory())
            }
            .build()
    }
}

/** يجيب مصغرات الفيديو الجاهزة من MediaStore (سريعة جداً) بدل فك الفيديو من جديد. */
class MediaStoreVideoThumbFetcher(
    private val ctx: Context,
    private val uri: Uri
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        if (Build.VERSION.SDK_INT < 29) return null
        return runCatching {
            val bmp = ctx.contentResolver.loadThumbnail(uri, Size(200, 200), null)
            DrawableResult(BitmapDrawable(ctx.resources, bmp), false, DataSource.DISK)
        }.getOrNull()
    }

    class Factory(private val ctx: Context) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val ok = Build.VERSION.SDK_INT >= 29 &&
                data.authority == "media" &&
                data.toString().contains("/video/")
            return if (ok) MediaStoreVideoThumbFetcher(ctx, data) else null
        }
    }
}

// ───────────────────────── Models ─────────────────────────

data class MediaItemModel(
    val id: Long,
    val uri: Uri,
    val title: String,
    val subtitle: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val folderName: String,
    val isVideo: Boolean,
    val albumArtUri: Uri?,
    val dateAdded: Long,
    val path: String = "",
    val mime: String = "",
    val customCoverPath: String? = null,
    val width: Int = 0,
    val height: Int = 0
) {
        /** فيديو طولي قصير من الريلز والتيك توك والتنزيلات فقط (مع استبعاد فيديوهات الكاميرا). */
    val isShort: Boolean
        get() {
            if (!isVideo || width <= 0 || height <= width || durationMs !in 1..300_000L) return false
            val p = path.lowercase(Locale.US)
            val f = folderName.lowercase(Locale.US)
            val name = fileName.lowercase(Locale.US)

            val isCameraOrScreen =
                p.contains("/dcim/camera") ||
                p.contains("/dcim/screenshots") ||
                p.contains("/screenrecorder") ||
                p.contains("/screen_recorder") ||
                f == "camera" ||
                f.contains("كاميرا") ||
                f.contains("screen") ||
                name.startsWith("vid_") ||
                name.startsWith("pxl_") ||
                name.startsWith("dsc_") ||
                name.startsWith("mov_")
            if (isCameraOrScreen) return false

            val socialKeywords = listOf(
                "tiktok", "instagram", "reels", "shorts", "facebook",
                "snaptube", "vidmate", "snapchat", "kwai", "likee",
                "youtube", "telegram", "whatsapp", "pinterest",
                "download", "movies", "seal", "1dm", "adm", "ssstik", "fbdown"
            )
            return socialKeywords.any { kw -> f.contains(kw) || p.contains(kw) || name.contains(kw) }
        }

    val uniqueKey: String get() = "${if (isVideo) "V" else "A"}_$id"
    val parentDir: String get() = path.substringBeforeLast('/', "")
    val fileName: String get() = path.substringAfterLast('/', title)
    fun isNew(nowSec: Long = System.currentTimeMillis() / 1000L): Boolean =
        dateAdded > 0 && nowSec - dateAdded < 48L * 3600L
}

enum class SortOption(val label: String) {
    NEWEST("الأحدث أولاً"),
    OLDEST("الأقدم أولاً"),
    NAME_ASC("الاسم (أ - ي)"),
    SIZE_DESC("الأكبر حجماً"),
    DURATION_DESC("الأطول مدة")
}

enum class LibTab(val label: String) {
    ALL("الكل"),
    VIDEO("فيديو"),
    SHORTS("شورتس ▶"),
    MUSIC("موسيقى"),
    FOLDERS("المجلدات"),
    FAVORITES("المفضلة ❤️"),
    HISTORY("السجل 🕒"),
    VAULT("الخزنة 🔒"),
    PLAYLISTS("القوائم 📚"),
    MOST_PLAYED("الأكثر تشغيلاً 🔥")
}

data class Bookmark(val posMs: Long, val name: String)
data class MetaOverride(val title: String?, val artist: String?, val coverPath: String?)

// ───────────────────────── Prefs ─────────────────────────

class SpiderPrefsManager(context: Context) {
    private val prefs = context.getSharedPreferences("spiderplay_v2_prefs", Context.MODE_PRIVATE)

    // المفضلة
    // مساعدات عامة للإعدادات
    fun getString(key: String, def: String?): String? = prefs.getString(key, def)
    fun setString(key: String, v: String) { prefs.edit().putString(key, v).apply() }
    fun getLong(key: String, def: Long): Long = prefs.getLong(key, def)
    fun setLong(key: String, v: Long) { prefs.edit().putLong(key, v).apply() }

    fun getFavorites(): Set<String> = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
    fun toggleFavorite(key: String): Set<String> {
        val cur = getFavorites().toMutableSet()
        if (!cur.add(key)) cur.remove(key)
        prefs.edit().putStringSet("favorites", cur).apply()
        return cur
    }
    fun setFavorites(keys: Set<String>, on: Boolean): Set<String> {
        val cur = getFavorites().toMutableSet()
        if (on) cur.addAll(keys) else cur.removeAll(keys)
        prefs.edit().putStringSet("favorites", cur).apply()
        return cur
    }

    // الخزنة
    fun getHiddenKeys(): Set<String> = prefs.getStringSet("vault_hidden", emptySet())?.toSet() ?: emptySet()
    fun toggleHidden(key: String): Set<String> {
        val cur = getHiddenKeys().toMutableSet()
        if (!cur.add(key)) cur.remove(key)
        prefs.edit().putStringSet("vault_hidden", cur).apply()
        return cur
    }
    fun addHidden(keys: Set<String>): Set<String> {
        val cur = getHiddenKeys().toMutableSet()
        cur.addAll(keys)
        prefs.edit().putStringSet("vault_hidden", cur).apply()
        return cur
    }
    fun getVaultPin(): String? = prefs.getString("vault_pin", null)
    fun setVaultPin(pin: String) { prefs.edit().putString("vault_pin", pin).apply() }

    // السجل
    fun getHistoryKeys(): List<String> {
        val raw = prefs.getString("history_keys", "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split("|").filter { it.isNotBlank() }
    }
    fun addHistory(key: String): List<String> {
        val list = getHistoryKeys().toMutableList()
        list.remove(key)
        list.add(0, key)
        val trimmed = list.take(60)
        prefs.edit().putString("history_keys", trimmed.joinToString("|")).apply()
        return trimmed
    }

    // الاستئناف
    fun saveResumePosition(key: String, positionMs: Long) {
        if (positionMs > 3000L) prefs.edit().putLong("resume_$key", positionMs).apply()
    }
    fun getResumePosition(key: String): Long = prefs.getLong("resume_$key", 0L)

    // العرض
    fun isGridView(): Boolean = prefs.getBoolean("is_grid_view", false)
    fun setGridView(grid: Boolean) { prefs.edit().putBoolean("is_grid_view", grid).apply() }
    fun getSortOption(): SortOption {
        val name = prefs.getString("sort_option", SortOption.NEWEST.name) ?: SortOption.NEWEST.name
        return runCatching { SortOption.valueOf(name) }.getOrDefault(SortOption.NEWEST)
    }
    fun setSortOption(o: SortOption) { prefs.edit().putString("sort_option", o.name).apply() }

    // الثيم والإعدادات
    fun getThemeName(): String = prefs.getString("layout_theme", "VISION_GLASS") ?: "VISION_GLASS"
    fun setThemeName(n: String) { prefs.edit().putString("layout_theme", n).apply() }
    fun getAccentName(): String = prefs.getString("accent_color", "SPIDER_CRIMSON") ?: "SPIDER_CRIMSON"
    fun setAccentName(n: String) { prefs.edit().putString("accent_color", n).apply() }
    fun getBool(key: String, def: Boolean): Boolean = prefs.getBoolean(key, def)
    fun setBool(key: String, v: Boolean) { prefs.edit().putBoolean(key, v).apply() }
    fun getInt(key: String, def: Int): Int = prefs.getInt(key, def)
    fun setInt(key: String, v: Int) { prefs.edit().putInt(key, v).apply() }

    // روابط الترجمة والكلمات اليدوية
    fun getLink(kind: String, key: String): String? = prefs.getString("${kind}_$key", null)
    fun setLink(kind: String, key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove("${kind}_$key") else putString("${kind}_$key", value) }.apply()
    }

    // قوائم التشغيل
    fun getPlaylists(): LinkedHashMap<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        val raw = prefs.getString("playlists_json", null) ?: return out
        runCatching {
            val obj = JSONObject(raw)
            obj.keys().forEach { name ->
                val arr = obj.getJSONArray(name)
                out[name] = List(arr.length()) { arr.getString(it) }
            }
        }
        return out
    }
    fun savePlaylists(map: Map<String, List<String>>) {
        val obj = JSONObject()
        map.forEach { (name, keys) -> obj.put(name, JSONArray(keys)) }
        prefs.edit().putString("playlists_json", obj.toString()).apply()
    }

    // الإحصائيات
    fun getPlayCounts(): Map<String, Int> {
        val out = HashMap<String, Int>()
        val raw = prefs.getString("play_counts", null) ?: return out
        runCatching {
            val obj = JSONObject(raw)
            obj.keys().forEach { out[it] = obj.getInt(it) }
        }
        return out
    }
    fun incrementPlay(key: String): Map<String, Int> {
        val m = getPlayCounts().toMutableMap()
        m[key] = (m[key] ?: 0) + 1
        val obj = JSONObject()
        m.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("play_counts", obj.toString()).apply()
        return m
    }
    fun getTotalListenMs(): Long = prefs.getLong("total_listen_ms", 0L)
    fun setTotalListenMs(v: Long) { prefs.edit().putLong("total_listen_ms", v).apply() }

    // العلامات (Bookmarks)
    fun getBookmarks(key: String): List<Bookmark> {
        val raw = prefs.getString("bookmarks_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONObject(raw).optJSONArray(key) ?: return emptyList()
            List(arr.length()) {
                val o = arr.getJSONObject(it)
                Bookmark(o.getLong("p"), o.getString("n"))
            }.sortedBy { it.posMs }
        }.getOrDefault(emptyList())
    }
    fun saveBookmarks(key: String, list: List<Bookmark>) {
        val root = runCatching { JSONObject(prefs.getString("bookmarks_json", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("p", it.posMs).put("n", it.name)) }
        if (list.isEmpty()) root.remove(key) else root.put(key, arr)
        prefs.edit().putString("bookmarks_json", root.toString()).apply()
    }

    // تعديل الوسوم والغلاف
    fun getMetaOverrides(): Map<String, MetaOverride> {
        val out = HashMap<String, MetaOverride>()
        val raw = prefs.getString("meta_json", null) ?: return out
        runCatching {
            val root = JSONObject(raw)
            root.keys().forEach { k ->
                val o = root.getJSONObject(k)
                out[k] = MetaOverride(
                    o.optString("t").ifBlank { null },
                    o.optString("a").ifBlank { null },
                    o.optString("c").ifBlank { null }
                )
            }
        }
        return out
    }
    fun setMetaOverride(key: String, m: MetaOverride?) {
        val root = runCatching { JSONObject(prefs.getString("meta_json", "{}") ?: "{}") }.getOrDefault(JSONObject())
        if (m == null) root.remove(key) else root.put(
            key,
            JSONObject().put("t", m.title ?: "").put("a", m.artist ?: "").put("c", m.coverPath ?: "")
        )
        prefs.edit().putString("meta_json", root.toString()).apply()
    }

    // المجلدات المخفية
    fun getHiddenFolders(): Set<String> = prefs.getStringSet("hidden_folders", emptySet())?.toSet() ?: emptySet()
    fun toggleHiddenFolder(dir: String): Set<String> {
        val cur = getHiddenFolders().toMutableSet()
        if (!cur.add(dir)) cur.remove(dir)
        prefs.edit().putStringSet("hidden_folders", cur).apply()
        return cur
    }

    // ── نسخ احتياطي واستعادة (JSON) ──
    fun exportJson(): String {
        val entries = JSONObject()
        prefs.all.forEach { (k, v) ->
            if (k == "vault_pin") return@forEach // لا نصدّر الرقم السري أبداً
            val o = JSONObject()
            when (v) {
                is String -> o.put("t", "s").put("v", v)
                is Boolean -> o.put("t", "b").put("v", v)
                is Long -> o.put("t", "l").put("v", v)
                is Int -> o.put("t", "i").put("v", v)
                is Float -> o.put("t", "f").put("v", v.toDouble())
                is Set<*> -> o.put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> return@forEach
            }
            entries.put(k, o)
        }
        return JSONObject()
            .put("app", "SpiderPlay")
            .put("version", 35)
            .put("exportedAt", System.currentTimeMillis())
            .put("entries", entries)
            .toString(2)
    }

    fun importJson(text: String): Boolean {
        return runCatching {
            val root = JSONObject(text)
            if (root.optString("app") != "SpiderPlay") return false
            val entries = root.getJSONObject("entries")
            val ed = prefs.edit()
            entries.keys().forEach { k ->
                if (k == "vault_pin") return@forEach
                val o = entries.getJSONObject(k)
                when (o.getString("t")) {
                    "s" -> ed.putString(k, o.getString("v"))
                    "b" -> ed.putBoolean(k, o.getBoolean("v"))
                    "l" -> ed.putLong(k, o.getLong("v"))
                    "i" -> ed.putInt(k, o.getInt("v"))
                    "f" -> ed.putFloat(k, o.getDouble("v").toFloat())
                    "set" -> {
                        val arr = o.getJSONArray("v")
                        ed.putStringSet(k, HashSet(List(arr.length()) { arr.getString(it) }))
                    }
                }
            }
            ed.apply()
            true
        }.getOrDefault(false)
    }
}

// ───────────────────────── تحميل الميديا ─────────────────────────

suspend fun loadDeviceMedia(context: Context): List<MediaItemModel> = withContext(Dispatchers.IO) {
    val result = ArrayList<MediaItemModel>(1500)
    val resolver = context.contentResolver

    runCatching {
        val proj = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATA, MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT
        )
        resolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idC = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val titleC = c.getColumnIndex(MediaStore.Video.Media.TITLE)
            val nameC = c.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
            val durC = c.getColumnIndex(MediaStore.Video.Media.DURATION)
            val sizeC = c.getColumnIndex(MediaStore.Video.Media.SIZE)
            val folderC = c.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val dateC = c.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
            val dataC = c.getColumnIndex(MediaStore.Video.Media.DATA)
            val mimeC = c.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
            val wC = c.getColumnIndex(MediaStore.Video.Media.WIDTH)
            val hC = c.getColumnIndex(MediaStore.Video.Media.HEIGHT)
            while (c.moveToNext()) {
                val id = c.getLong(idC)
                val t = if (titleC >= 0) c.getString(titleC) else null
                val n = if (nameC >= 0) c.getString(nameC) else null
                val title = t?.takeIf { it.isNotBlank() } ?: n ?: "فيديو"
                val folder = (if (folderC >= 0) c.getString(folderC) else null) ?: "عام"
                val size = if (sizeC >= 0) c.getLong(sizeC) else 0L
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                result.add(
                    MediaItemModel(
                        id = id, uri = uri, title = title,
                        subtitle = "$folder • ${formatSize(size)}",
                        durationMs = if (durC >= 0) c.getLong(durC) else 0L,
                        sizeBytes = size, folderName = folder, isVideo = true, albumArtUri = uri,
                        dateAdded = if (dateC >= 0) c.getLong(dateC) else 0L,
                        path = (if (dataC >= 0) c.getString(dataC) else null) ?: "",
                        mime = (if (mimeC >= 0) c.getString(mimeC) else null) ?: "video/*",
                        width = if (wC >= 0) c.getInt(wC) else 0, height = if (hC >= 0) c.getInt(hC) else 0
                    )
                )
            }
        }
    }

    runCatching {
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.BUCKET_DISPLAY_NAME, MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.MIME_TYPE
        )
        resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
            "${MediaStore.Audio.Media.DURATION} > 4000", null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idC = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleC = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistC = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumC = c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val durC = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val sizeC = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val folderC = c.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            val dateC = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val dataC = c.getColumnIndex(MediaStore.Audio.Media.DATA)
            val mimeC = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            while (c.moveToNext()) {
                val id = c.getLong(idC)
                val title = (if (titleC >= 0) c.getString(titleC) else null) ?: "مقطع صوتي"
                val artistRaw = if (artistC >= 0) c.getString(artistC) else null
                val artist = if (artistRaw.isNullOrBlank() || artistRaw == "<unknown>") "فنان غير معروف" else artistRaw
                val albumId = if (albumC >= 0) c.getLong(albumC) else 0L
                val folder = (if (folderC >= 0) c.getString(folderC) else null) ?: "موسيقى"
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                result.add(
                    MediaItemModel(
                        id = id, uri = uri, title = title, subtitle = artist,
                        durationMs = if (durC >= 0) c.getLong(durC) else 0L,
                        sizeBytes = if (sizeC >= 0) c.getLong(sizeC) else 0L,
                        folderName = folder, isVideo = false,
                        albumArtUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId),
                        dateAdded = if (dateC >= 0) c.getLong(dateC) else 0L,
                        path = (if (dataC >= 0) c.getString(dataC) else null) ?: "",
                        mime = (if (mimeC >= 0) c.getString(mimeC) else null) ?: "audio/*"
                    )
                )
            }
        }
    }
    result.sortedByDescending { it.dateAdded }
}

/** يطبّق تعديلات الوسوم والغلاف المحفوظة محلياً (بعيداً عن الـ Main Thread). */
suspend fun applyOverrides(
    list: List<MediaItemModel>,
    overrides: Map<String, MetaOverride>
): List<MediaItemModel> = withContext(Dispatchers.Default) {
    if (overrides.isEmpty()) list else list.map { m ->
        val o = overrides[m.uniqueKey] ?: return@map m
        m.copy(
            title = o.title ?: m.title,
            subtitle = o.artist ?: m.subtitle,
            customCoverPath = o.coverPath
        )
    }
}

// ───────────────────────── الفلترة والفرز (Default dispatcher) ─────────────────────────

data class LibraryQuery(
    val tab: LibTab,
    val folder: String?,
    val search: String,
    val favorites: Set<String>,
    val hiddenKeys: Set<String>,
    val hiddenFolders: Set<String>,
    val history: List<String>,
    val sort: SortOption,
    val playCounts: Map<String, Int>,
    val playlistKeys: List<String>?
)

suspend fun runLibraryQuery(all: List<MediaItemModel>, q: LibraryQuery): List<MediaItemModel> =
    withContext(Dispatchers.Default) {
        val needle = q.search.trim()
        val keyIndex: Map<String, MediaItemModel>? =
            if (q.tab == LibTab.PLAYLISTS && q.playlistKeys != null) all.associateBy { it.uniqueKey } else null

        if (keyIndex != null) {
            return@withContext q.playlistKeys!!.mapNotNull { keyIndex[it] }.filter {
                needle.isBlank() || it.title.contains(needle, true) || it.subtitle.contains(needle, true)
            }
        }

        val base = all.filter { item ->
            val inVault = q.hiddenKeys.contains(item.uniqueKey)
            if (q.tab == LibTab.VAULT) return@filter inVault
            if (inVault) return@filter false
            if (item.parentDir.isNotEmpty() && q.hiddenFolders.contains(item.parentDir)) return@filter false
            val tabOk = when (q.tab) {
                LibTab.VIDEO -> item.isVideo
                LibTab.SHORTS -> item.isShort
                LibTab.MUSIC -> !item.isVideo
                LibTab.FOLDERS -> q.folder == null || item.folderName == q.folder
                LibTab.FAVORITES -> q.favorites.contains(item.uniqueKey)
                LibTab.HISTORY -> q.history.contains(item.uniqueKey)
                LibTab.MOST_PLAYED -> (q.playCounts[item.uniqueKey] ?: 0) > 0
                else -> true
            }
            tabOk && (needle.isBlank() ||
                item.title.contains(needle, true) || item.subtitle.contains(needle, true))
        }

        when (q.tab) {
            LibTab.HISTORY -> base.sortedBy { q.history.indexOf(it.uniqueKey) }
            LibTab.MOST_PLAYED -> base.sortedByDescending { q.playCounts[it.uniqueKey] ?: 0 }
            else -> when (q.sort) {
                SortOption.NEWEST -> base.sortedByDescending { it.dateAdded }
                SortOption.OLDEST -> base.sortedBy { it.dateAdded }
                SortOption.NAME_ASC -> base.sortedBy { it.title.lowercase() }
                SortOption.SIZE_DESC -> base.sortedByDescending { it.sizeBytes }
                SortOption.DURATION_DESC -> base.sortedByDescending { it.durationMs }
            }
        }
    }

data class FolderGroup(val name: String, val count: Int, val sampleDir: String)

suspend fun groupFolders(
    all: List<MediaItemModel>,
    hiddenKeys: Set<String>,
    hiddenFolders: Set<String>
): List<FolderGroup> = withContext(Dispatchers.Default) {
    all.asSequence()
        .filter { !hiddenKeys.contains(it.uniqueKey) && !(it.parentDir.isNotEmpty() && hiddenFolders.contains(it.parentDir)) }
        .groupBy { it.folderName }
        .map { (name, items) -> FolderGroup(name, items.size, items.first().parentDir) }
        .sortedBy { it.name.lowercase() }
}

// ── شجرة المجلدات الهرمية ──

data class TreeListing(val dirs: List<Pair<String, Int>>, val files: List<MediaItemModel>)

fun storageRoot(): String = Environment.getExternalStorageDirectory().absolutePath

suspend fun buildTreeListing(
    all: List<MediaItemModel>,
    dir: String,
    hiddenKeys: Set<String>,
    hiddenFolders: Set<String>
): TreeListing = withContext(Dispatchers.Default) {
    val prefix = "$dir/"
    val counts = LinkedHashMap<String, Int>()
    val files = ArrayList<MediaItemModel>()
    for (m in all) {
        if (m.path.isEmpty() || hiddenKeys.contains(m.uniqueKey)) continue
        if (hiddenFolders.contains(m.parentDir)) continue
        if (!m.path.startsWith(prefix)) continue
        val rest = m.path.substring(prefix.length)
        val slash = rest.indexOf('/')
        if (slash < 0) files.add(m) else {
            val child = prefix + rest.substring(0, slash)
            counts[child] = (counts[child] ?: 0) + 1
        }
    }
    TreeListing(
        counts.entries.map { it.key to it.value }.sortedBy { it.first.lowercase() },
        files.sortedBy { it.title.lowercase() }
    )
}

fun breadcrumbFor(dir: String): String {
    val root = storageRoot()
    if (dir == root) return "Internal Storage"
    val rel = dir.removePrefix("$root/")
    return "Internal Storage > " + rel.split('/').joinToString(" > ")
}

// ── المكرر والملفات الكبيرة ──

data class CleanerResult(val duplicates: List<List<MediaItemModel>>, val large: List<MediaItemModel>)

suspend fun scanForCleaner(all: List<MediaItemModel>): CleanerResult = withContext(Dispatchers.Default) {
    val dups = all.filter { it.sizeBytes > 0 }
        .groupBy { Triple(it.sizeBytes, it.durationMs / 1000L, it.fileName.lowercase().ifEmpty { it.title.lowercase() }) }
        .values.filter { it.size > 1 }
        .let { exact ->
            // مجموعة ثانية: نفس الحجم بالبايت ونفس النوع (مكرر باسم مختلف)
            val used = exact.flatten().map { it.uniqueKey }.toSet()
            val bySize = all.filter { it.sizeBytes > 0 && !used.contains(it.uniqueKey) }
                .groupBy { Pair(it.sizeBytes, it.isVideo) }
                .values.filter { it.size > 1 }
            exact + bySize
        }
        .sortedByDescending { g -> g.sumOf { it.sizeBytes } }
    val large = all.filter { it.sizeBytes > 500L * 1024L * 1024L }.sortedByDescending { it.sizeBytes }
    CleanerResult(dups, large)
}

// ───────────────────────── تنسيقات ─────────────────────────

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(Locale.US, "%.1f GB", mb / 1024.0)
    else String.format(Locale.US, "%.1f MB", mb)
}

fun formatListenTime(ms: Long): String {
    val totalMin = ms / 60_000L
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}س ${m}د" else "${m} دقيقة"
}
