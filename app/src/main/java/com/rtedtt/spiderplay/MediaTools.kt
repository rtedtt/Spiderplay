package com.rtedtt.spiderplay

import android.app.RecoverableSecurityException
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

// ───────────────────────── الكلمات المتزامنة .lrc ─────────────────────────

data class LrcLine(val timeMs: Long, val text: String)

private val lrcTimeRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

fun parseLrc(text: String): List<LrcLine> {
    val out = ArrayList<LrcLine>()
    text.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.isEmpty()) return@forEach
        val matches = lrcTimeRegex.findAll(line).toList()
        if (matches.isEmpty()) return@forEach
        val lyric = line.substring(matches.last().range.last + 1).trim()
        matches.forEach { m ->
            val min = m.groupValues[1].toLong()
            val sec = m.groupValues[2].toLong()
            val fracStr = m.groupValues[3]
            val ms = when (fracStr.length) {
                0 -> 0L
                1 -> fracStr.toLong() * 100
                2 -> fracStr.toLong() * 10
                else -> fracStr.take(3).toLong()
            }
            out.add(LrcLine(min * 60_000L + sec * 1000L + ms, lyric))
        }
    }
    return out.sortedBy { it.timeMs }
}

// ───────────────────────── الترجمة .srt / .vtt ─────────────────────────

data class SubCue(val startMs: Long, val endMs: Long, val text: String)

private val cueTimeRegex = Regex("""(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[.,](\d{1,3})""")

private fun toMs(h: String, m: String, s: String, ms: String): Long {
    val hh = if (h.isEmpty()) 0L else h.toLong()
    val frac = when (ms.length) { 1 -> ms.toLong() * 100; 2 -> ms.toLong() * 10; else -> ms.take(3).toLong() }
    return hh * 3_600_000L + m.toLong() * 60_000L + s.toLong() * 1000L + frac
}

fun parseSubtitles(textRaw: String): List<SubCue> {
    val text = textRaw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
    val out = ArrayList<SubCue>()
    text.split(Regex("\n\\s*\n")).forEach { block ->
        val lines = block.trim().split('\n')
        val idx = lines.indexOfFirst { cueTimeRegex.containsMatchIn(it) }
        if (idx < 0) return@forEach
        val m = cueTimeRegex.find(lines[idx]) ?: return@forEach
        val g = m.groupValues
        val start = toMs(g[1], g[2], g[3], g[4])
        val end = toMs(g[5], g[6], g[7], g[8])
        val body = lines.drop(idx + 1).joinToString("\n")
            .replace(Regex("<[^>]+>"), "")
            .replace(Regex("\\{\\\\[^}]*}"), "")
            .trim()
        if (body.isNotEmpty()) out.add(SubCue(start, end, body))
    }
    return out.sortedBy { it.startMs }
}

// ───────────────────────── قراءة الملفات ─────────────────────────

fun readSiblingText(item: MediaItemModel, exts: List<String>): String? {
    if (item.path.isBlank()) return null
    val base = item.path.substringBeforeLast('.', item.path)
    for (e in exts) {
        for (variant in listOf(e, e.uppercase())) {
            val f = File("$base.$variant")
            val t = runCatching { if (f.isFile && f.canRead()) decodeTextSmart(f.readBytes()) else null }.getOrNull()
            if (!t.isNullOrBlank()) return t
        }
    }
    return null
}

/** فكّ ترميز ذكي: UTF-8 الصارم أولاً، وإن فشل (ترجمات عربية قديمة) نستخدم windows-1256. */
fun decodeTextSmart(bytes: ByteArray): String {
    val clean = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) bytes.copyOfRange(3, bytes.size) else bytes
    return try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(clean)).toString()
    } catch (e: java.nio.charset.CharacterCodingException) {
        String(clean, java.nio.charset.Charset.forName("windows-1256"))
    }
}

suspend fun readUriText(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching { ctx.contentResolver.openInputStream(uri)?.use { decodeTextSmart(it.readBytes()) } }.getOrNull()
}

suspend fun copyCoverImage(ctx: Context, src: Uri, key: String): String? = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(ctx.filesDir, "covers").apply { mkdirs() }
        val dst = File(dir, "${key}_${System.currentTimeMillis()}.img")
        ctx.contentResolver.openInputStream(src)?.use { input -> dst.outputStream().use { input.copyTo(it) } }
        dst.absolutePath
    }.getOrNull()
}

fun sanitizeFileName(s: String): String =
    s.replace(Regex("""[\\/:*?"<>|\n\r\t]"""), "_").trim().take(80).ifEmpty { "SpiderPlay" }

// ───────────────────────── مخرجات الملفات (Music/…) ─────────────────────────

class OutTarget(val uri: Uri, val pfd: ParcelFileDescriptor, val file: File?)

fun openAudioOutput(ctx: Context, name: String, mime: String, relDir: String, ringtone: Boolean): OutTarget? {
    val resolver = ctx.contentResolver
    return if (Build.VERSION.SDK_INT >= 29) {
        val cv = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/$relDir")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
            if (ringtone) {
                put(MediaStore.Audio.Media.IS_RINGTONE, 1)
                put(MediaStore.Audio.Media.IS_MUSIC, 0)
            } else put(MediaStore.Audio.Media.IS_MUSIC, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv) ?: return null
        val pfd = resolver.openFileDescriptor(uri, "rw") ?: return null
        OutTarget(uri, pfd, null)
    } else {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), relDir).apply { mkdirs() }
        val f = File(dir, name)
        val pfd = ParcelFileDescriptor.open(
            f, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        )
        OutTarget(Uri.fromFile(f), pfd, f)
    }
}

fun finishAudioOutput(ctx: Context, t: OutTarget, success: Boolean): Uri? {
    runCatching { t.pfd.close() }
    val resolver = ctx.contentResolver
    return if (Build.VERSION.SDK_INT >= 29) {
        if (success) {
            runCatching {
                val cv = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                resolver.update(t.uri, cv, null, null)
            }
            t.uri
        } else {
            runCatching { resolver.delete(t.uri, null, null) }
            null
        }
    } else {
        val f = t.file
        if (success && f != null) {
            MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), null, null)
            contentUriForPath(ctx, f.absolutePath) ?: Uri.fromFile(f)
        } else {
            runCatching { f?.delete() }
            null
        }
    }
}

fun contentUriForPath(ctx: Context, path: String): Uri? = runCatching {
    ctx.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Audio.Media._ID),
        "${MediaStore.Audio.Media.DATA}=?", arrayOf(path), null
    )?.use { c ->
        if (c.moveToFirst()) android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0)) else null
    }
}.getOrNull()

// ───────────────────────── قص الصوت + استخراج الصوت من الفيديو ─────────────────────────

/**
 * يقص مقطعاً صوتياً [startUs, endUs] من ملف صوت/فيديو ويحفظه في Music/<relDir>/ بدون إنترنت.
 * - MP3  : نسخ إطارات خام (يبقى MP3)
 * - AAC/AMR : حاوية MPEG-4 (.m4a) عبر MediaMuxer
 * - Opus/Vorbis : حاوية OGG (Android 10+)
 * يجب استدعاؤها من خيط IO.
 */
fun extractAudioRange(
    ctx: Context,
    src: Uri,
    startUs: Long,
    endUs: Long,
    baseName: String,
    relDir: String,
    ringtone: Boolean,
    onProgress: (Float) -> Unit
): Result<Uri> = runCatching {
    val ex = MediaExtractor()
    try {
        ex.setDataSource(ctx, src, null)
        var audioIdx = -1
        var fmt: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            val m = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (m.startsWith("audio/")) { audioIdx = i; fmt = f; break }
        }
        if (audioIdx < 0 || fmt == null) error("لا يوجد مسار صوتي في هذا الملف")
        ex.selectTrack(audioIdx)
        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: error("صيغة غير معروفة")
        val durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
        val realEnd = if (endUs == Long.MAX_VALUE) (if (durationUs > 0) durationUs else Long.MAX_VALUE) else endUs
        val span = (if (realEnd == Long.MAX_VALUE) 1L else (realEnd - startUs)).coerceAtLeast(1L)

        // -1 = نسخ خام لـ MP3
        val ext: String
        val outMime: String
        val container: Int
        when {
            mime == "audio/mpeg" -> { ext = "mp3"; outMime = "audio/mpeg"; container = -1 }
            mime == "audio/mp4a-latm" || mime == "audio/3gpp" || mime == "audio/amr-wb" -> {
                ext = "m4a"; outMime = "audio/mp4"; container = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }
            (mime == "audio/opus" || mime == "audio/vorbis") && Build.VERSION.SDK_INT >= 29 -> {
                ext = "ogg"; outMime = "audio/ogg"; container = MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
            }
            else -> error("صيغة الصوت ($mime) غير مدعومة للقص المباشر بدون ترميز")
        }

        val name = "${sanitizeFileName(baseName)}_${System.currentTimeMillis() % 100000}.$ext"
        val out = openAudioOutput(ctx, name, outMime, relDir, ringtone) ?: error("تعذر إنشاء ملف الإخراج")
        var ok = false
        var resultUri: Uri? = null
        try {
            ex.seekTo(startUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val buf = ByteBuffer.allocate(512 * 1024)
            if (container == -1) {
                FileOutputStream(out.pfd.fileDescriptor).use { os ->
                    while (true) {
                        buf.clear()
                        val sz = ex.readSampleData(buf, 0)
                        if (sz < 0) break
                        val t = ex.sampleTime
                        if (t > realEnd) break
                        os.write(buf.array(), 0, sz)
                        onProgress(((t - startUs).toFloat() / span).coerceIn(0f, 1f))
                        ex.advance()
                    }
                    os.flush()
                }
            } else {
                val mux = MediaMuxer(out.pfd.fileDescriptor, container)
                try {
                    val track = mux.addTrack(fmt)
                    mux.start()
                    val info = android.media.MediaCodec.BufferInfo()
                    var firstT = -1L
                    while (true) {
                        buf.clear()
                        val sz = ex.readSampleData(buf, 0)
                        if (sz < 0) break
                        val t = ex.sampleTime
                        if (t > realEnd) break
                        if (firstT < 0) firstT = t
                        info.set(0, sz, t - firstT, ex.sampleFlags)
                        mux.writeSampleData(track, buf, info)
                        onProgress(((t - startUs).toFloat() / span).coerceIn(0f, 1f))
                        ex.advance()
                    }
                } finally {
                    runCatching { mux.stop() }
                    runCatching { mux.release() }
                }
            }
            ok = true
        } finally {
            resultUri = finishAudioOutput(ctx, out, ok)
            if (ok) onProgress(1f)
        }
        resultUri ?: error("فشل حفظ الملف")
    } finally {
        runCatching { ex.release() }
    }
}

// ───────────────────────── نغمة الرنين ─────────────────────────

fun canWriteSettings(ctx: Context): Boolean = Settings.System.canWrite(ctx)

fun writeSettingsIntent(ctx: Context): Intent =
    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

fun setAsRingtone(ctx: Context, uri: Uri): Boolean = runCatching {
    RingtoneManager.setActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE, uri)
    true
}.getOrDefault(false)

fun allFilesAccessGranted(): Boolean =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true

fun allFilesAccessIntent(ctx: Context): Intent =
    if (Build.VERSION.SDK_INT >= 30) {
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
    } else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

// ───────────────────────── لقطة الشاشة + مصغرات الشريط ─────────────────────────

suspend fun saveVideoFrame(ctx: Context, src: Uri, posMs: Long): Result<Uri> = withContext(Dispatchers.IO) {
    runCatching {
        val r = MediaMetadataRetriever()
        val bmp: Bitmap
        try {
            r.setDataSource(ctx, src)
            bmp = r.getFrameAtTime(posMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST) ?: error("تعذر التقاط الإطار")
        } finally { runCatching { r.release() } }
        val name = "SpiderPlay_${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SpiderPlay")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: error("تعذر الحفظ")
            ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            cv.clear(); cv.put(MediaStore.Images.Media.IS_PENDING, 0)
            ctx.contentResolver.update(uri, cv, null, null)
            uri
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "SpiderPlay").apply { mkdirs() }
            val f = File(dir, name)
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), null, null)
            Uri.fromFile(f)
        }
    }
}

/** يجلب إطارات الفيديو لمعاينة الشريط وحساب لون الهالة؛ آمن للاستدعاء المتزامن. */
class FrameGrabber(private val ctx: Context, private val uri: Uri) {
    private val mutex = Mutex()
    private var retriever: MediaMetadataRetriever? = null

    private fun ensure(): MediaMetadataRetriever? {
        if (retriever == null) {
            retriever = runCatching {
                MediaMetadataRetriever().also { it.setDataSource(ctx, uri) }
            }.getOrNull()
        }
        return retriever
    }

    suspend fun frameAt(posMs: Long, width: Int = 192): Bitmap? = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val raw = ensure()?.getFrameAtTime(posMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@runCatching null
                val h = (width.toFloat() * raw.height / raw.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, width, h, true).also { if (it !== raw) raw.recycle() }
            }.getOrNull()
        }
    }

    fun release() {
        runCatching { retriever?.release() }
        retriever = null
    }
}

fun averageColor(bmp: Bitmap): Color {
    val one = Bitmap.createScaledBitmap(bmp, 1, 1, true)
    val px = one.getPixel(0, 0)
    if (one !== bmp) one.recycle()
    val r = (px shr 16 and 0xFF) / 255f
    val g = (px shr 8 and 0xFF) / 255f
    val b = (px and 0xFF) / 255f
    // نرفع الإشباع قليلاً ليظهر الهالة بوضوح
    val boost = 1.25f
    val m = (r + g + b) / 3f
    return Color(
        (m + (r - m) * boost).coerceIn(0f, 1f),
        (m + (g - m) * boost).coerceIn(0f, 1f),
        (m + (b - m) * boost).coerceIn(0f, 1f)
    )
}

// ───────────────────────── فاحص الكودك والميديا ─────────────────────────

fun prettyCodec(mime: String?): String = when (mime) {
    null -> "—"
    "video/avc" -> "H.264 / AVC"
    "video/hevc" -> "H.265 / HEVC"
    "video/x-vnd.on2.vp9" -> "VP9"
    "video/x-vnd.on2.vp8" -> "VP8"
    "video/av01" -> "AV1"
    "video/mp4v-es" -> "MPEG-4 Visual"
    "video/3gpp" -> "H.263"
    "audio/mp4a-latm" -> "AAC"
    "audio/mpeg" -> "MP3"
    "audio/opus" -> "Opus"
    "audio/vorbis" -> "Vorbis"
    "audio/flac" -> "FLAC"
    "audio/ac3" -> "Dolby AC-3"
    "audio/eac3" -> "Dolby E-AC-3"
    "audio/raw" -> "PCM / WAV"
    "audio/amr-wb", "audio/3gpp" -> "AMR"
    else -> mime
}

suspend fun inspectMedia(ctx: Context, item: MediaItemModel): List<Pair<String, String>> = withContext(Dispatchers.IO) {
    val rows = ArrayList<Pair<String, String>>()
    rows += "الاسم" to item.title
    rows += "النوع" to if (item.isVideo) "فيديو" else "صوت"
    rows += "المدة" to formatDuration(item.durationMs)
    rows += "الحجم" to "${formatSize(item.sizeBytes)} (${item.sizeBytes} بايت)"
    rows += "المسار" to item.path.ifBlank { item.uri.toString() }
    rows += "الحاوية (MIME)" to item.mime

    runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, item.uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.let {
                rows += "معدل البت الكلي" to "${it / 1000} kbps"
            }
            if (item.isVideo) {
                val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                if (w != null && h != null) rows += "الدقة" to "${w}×${h}${if (rot != null && rot != "0") " (تدوير $rot°)" else ""}"
            }
        } finally { runCatching { r.release() } }
    }

    runCatching {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, item.uri, null)
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    rows += "كودك الفيديو" to prettyCodec(mime)
                    if (f.containsKey(MediaFormat.KEY_WIDTH) && f.containsKey(MediaFormat.KEY_HEIGHT)) {
                        rows += "دقة المسار" to "${f.getInteger(MediaFormat.KEY_WIDTH)}×${f.getInteger(MediaFormat.KEY_HEIGHT)}"
                    }
                    if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        val fps = runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
                            .getOrElse { runCatching { f.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(0f) }
                        if (fps > 0f) rows += "معدل الإطارات" to "${"%.2f".format(fps)} FPS"
                    }
                    if (f.containsKey(MediaFormat.KEY_BIT_RATE)) rows += "بت الفيديو" to "${f.getInteger(MediaFormat.KEY_BIT_RATE) / 1000} kbps"
                } else if (mime.startsWith("audio/")) {
                    rows += "كودك الصوت" to prettyCodec(mime)
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rows += "التردد" to "${f.getInteger(MediaFormat.KEY_SAMPLE_RATE)} Hz"
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) rows += "القنوات" to "${f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)}"
                    if (f.containsKey(MediaFormat.KEY_BIT_RATE)) rows += "بت الصوت" to "${f.getInteger(MediaFormat.KEY_BIT_RATE) / 1000} kbps"
                }
            }
        } finally { runCatching { ex.release() } }
    }
    rows
}

// ───────────────────────── إعادة التسمية والحذف ─────────────────────────

class OpOutcome(val done: Boolean, val sender: IntentSender? = null, val error: String? = null)

fun writeRequestSender(ctx: Context, uris: List<Uri>): IntentSender? =
    if (Build.VERSION.SDK_INT >= 30) MediaStore.createWriteRequest(ctx.contentResolver, uris).intentSender else null

fun deleteRequestSender(ctx: Context, uris: List<Uri>): IntentSender? =
    if (Build.VERSION.SDK_INT >= 30) MediaStore.createDeleteRequest(ctx.contentResolver, uris).intentSender else null

/** يغيّر الاسم المعروض مع الحفاظ على الامتداد. على Android 10 قد يرجع sender لطلب إذن المستخدم. */
fun applyRename(ctx: Context, item: MediaItemModel, newBaseName: String): OpOutcome {
    val ext = item.fileName.substringAfterLast('.', "")
    val clean = sanitizeFileName(newBaseName)
    val newName = if (ext.isNotEmpty()) "$clean.$ext" else clean
    return try {
        val cv = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) }
        val n = ctx.contentResolver.update(item.uri, cv, null, null)
        if (n > 0) OpOutcome(true) else OpOutcome(false, error = "لم يتم التغيير")
    } catch (e: RecoverableSecurityException) {
        OpOutcome(false, e.userAction.actionIntent.intentSender)
    } catch (e: Exception) {
        OpOutcome(false, error = e.message ?: "فشل")
    }
}

/** حذف مباشر لأندرويد 10 وما قبله (على 11+ نستخدم deleteRequestSender). */
fun deleteLegacy(ctx: Context, uris: List<Uri>): OpOutcome {
    return try {
        uris.forEach { ctx.contentResolver.delete(it, null, null) }
        OpOutcome(true)
    } catch (e: RecoverableSecurityException) {
        OpOutcome(false, e.userAction.actionIntent.intentSender)
    } catch (e: Exception) {
        OpOutcome(false, error = e.message ?: "فشل الحذف")
    }
}

// ───────────────────────── المسح العميق ─────────────────────────

private val mediaExts = setOf(
    "mp4", "mkv", "avi", "mov", "webm", "3gp", "flv", "wmv", "m4v", "ts",
    "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma", "amr"
)

/** يمشي على التخزين كله ويطلب فهرسة أي ملف ميديا (يرجع عدد الملفات التي تم إرسالها للفهرسة). */
suspend fun deepScanStorage(ctx: Context): Int = withContext(Dispatchers.IO) {
    val root = Environment.getExternalStorageDirectory()
    val found = ArrayList<String>(2048)
    runCatching {
        root.walkTopDown()
            .onEnter { d -> !(d.absolutePath.contains("/Android/data") || d.absolutePath.contains("/Android/obb")) }
            .forEach { f -> if (f.isFile && f.extension.lowercase() in mediaExts) found.add(f.absolutePath) }
    }
    if (found.isEmpty()) return@withContext 0
    val done = AtomicInteger(0)
    val all = CompletableDeferred<Unit>()
    found.chunked(200).forEach { chunk ->
        MediaScannerConnection.scanFile(ctx, chunk.toTypedArray(), null) { _, _ ->
            if (done.incrementAndGet() >= found.size) all.complete(Unit)
        }
    }
    withTimeoutOrNull(90_000L) { all.await() }
    found.size
}

// ───────────────────────── البحث الصوتي ─────────────────────────

fun voiceSearchIntent(): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PROMPT, "قل اسم الفيديو أو الأغنية")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }

// ───────────────────────── الهز للتخطي + فصل السماعة ─────────────────────────

@Composable
fun ShakeEffect(enabled: Boolean, onShake: () -> Unit) {
    val ctx = LocalContext.current
    val current by rememberUpdatedState(onShake)
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var last = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val gx = e.values[0] / SensorManager.GRAVITY_EARTH
                val gy = e.values[1] / SensorManager.GRAVITY_EARTH
                val gz = e.values[2] / SensorManager.GRAVITY_EARTH
                val g = sqrt(gx * gx + gy * gy + gz * gz)
                val now = System.currentTimeMillis()
                if (g > 2.7f && now - last > 900) {
                    last = now
                    current()
                }
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        if (sm != null && sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(listener) }
    }
}

@Composable
fun HeadsetDisconnectEffect(onNoisy: () -> Unit) {
    val ctx = LocalContext.current
    val current by rememberUpdatedState(onNoisy)
    DisposableEffect(ctx) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) current()
            }
        }
        ContextCompat.registerReceiver(
            ctx, receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { ctx.unregisterReceiver(receiver) } }
    }
}

fun decodeCover(path: String?): Bitmap? = path?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
