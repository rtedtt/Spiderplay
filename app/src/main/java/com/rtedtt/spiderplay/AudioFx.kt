package com.rtedtt.spiderplay

import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * مؤثرات صوتية كسولة (Lazy) — لا يُنشأ أي مؤثر إلا إذا حرّك المستخدم شريطاً بعيداً عن الافتراضي،
 * ويُحرَّر فور عودته للمسطّح؛ هكذا يبقى مسار A2DP على البلوتوث نقياً.
 * التوازن اليمين/الشمال والمونو والـ Pre-Amp السالب تُنفَّذ عبر ChannelMixingAudioProcessor داخل PlayerHolder
 * (يكون غير فعّال تماماً عند القيم الافتراضية).
 */
class AudioFx {
    private var sessionId = 0
    private var eq: Equalizer? = null
    private var loud: LoudnessEnhancer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var dyn: DynamicsProcessing? = null

    var bands: List<Float> = List(5) { 0.5f }
    var loudness: Float = 0f
    var bassStrength: Float = 0f
    var virtStrength: Float = 0f
    var balance: Float = 0f          // -1 شمال … +1 يمين
    var mono: Boolean = false
    var preAmpDb: Float = 0f         // -6 … +6
    var nightMode: Boolean = false   // ضاغط/محدد ديناميكي

    val isFlat: Boolean
        get() = bands.all { abs(it - 0.5f) < 0.02f } && loudness <= 0.01f && bassStrength <= 0.01f &&
            virtStrength <= 0.01f && abs(balance) < 0.02f && !mono && abs(preAmpDb) < 0.1f && !nightMode

    /** تقدير هامش الصوت (Headroom) بالديسيبل: كل ما قلّ زاد خطر التشويه. */
    fun estimatedBoostDb(): Float {
        val eqBoost = max(0f, (bands.maxOrNull() ?: 0.5f) - 0.5f) * 24f
        return eqBoost + loudness * 15f + max(0f, preAmpDb) + bassStrength * 6f
    }

    fun bindSession(id: Int) {
        if (id != sessionId) {
            releaseAll()
            sessionId = id
        }
        apply()
    }

    fun apply() {
        PlayerHolder.applyChannelMix(balance, mono, preAmpDb)
        val sid = sessionId
        if (sid == 0) return
        runCatching {
            if (bands.all { abs(it - 0.5f) < 0.02f }) {
                eq?.let { it.enabled = false; it.release() }; eq = null
            } else {
                val e = eq ?: Equalizer(0, sid).also { eq = it }
                val r = e.bandLevelRange
                bands.forEachIndexed { i, v ->
                    if (i < e.numberOfBands) e.setBandLevel(i.toShort(), (r[0] + v * (r[1] - r[0])).toInt().toShort())
                }
                e.enabled = true
            }
        }
        runCatching {
            val gainMb = (loudness * 1500).toInt() + (max(0f, preAmpDb) * 100).toInt()
            if (gainMb <= 5) {
                loud?.let { it.enabled = false; it.release() }; loud = null
            } else {
                val l = loud ?: LoudnessEnhancer(sid).also { loud = it }
                l.setTargetGain(gainMb)
                l.enabled = true
            }
        }
        runCatching {
            if (bassStrength <= 0.01f) {
                bass?.let { it.enabled = false; it.release() }; bass = null
            } else {
                val b = bass ?: BassBoost(0, sid).also { bass = it }
                if (b.strengthSupported) b.setStrength((bassStrength * 1000).toInt().toShort())
                b.enabled = true
            }
        }
        runCatching {
            if (virtStrength <= 0.01f) {
                virt?.let { it.enabled = false; it.release() }; virt = null
            } else {
                val v = virt ?: Virtualizer(0, sid).also { virt = it }
                if (v.strengthSupported) v.setStrength((virtStrength * 1000).toInt().toShort())
                v.enabled = true
            }
        }
        // الوضع الليلي: محدد/ضاغط (API 28+)، ويُحرَّر كلياً عند الإطفاء
        runCatching {
            if (!nightMode || Build.VERSION.SDK_INT < 28) {
                dyn?.let { it.enabled = false; it.release() }; dyn = null
            } else {
                val d = dyn ?: DynamicsProcessing(
                    0, sid,
                    DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                        false, 0, false, 0, false, 0, true
                    ).build()
                ).also { dyn = it }
                val limiter = DynamicsProcessing.Limiter(true, true, 0, 1f, 80f, 8f, -14f, 3f)
                d.setLimiterAllChannelsTo(limiter)
                d.enabled = true
            }
        }
    }

    /** إعادة ضبط مخرج الصوت: صفّر كل شيء وحرّر المؤثرات. */
    fun resetAll() {
        bands = List(5) { 0.5f }
        loudness = 0f; bassStrength = 0f; virtStrength = 0f
        balance = 0f; mono = false; preAmpDb = 0f; nightMode = false
        releaseAll()
        PlayerHolder.applyChannelMix(0f, false, 0f)
    }

    fun releaseAll() {
        runCatching { eq?.release() }; eq = null
        runCatching { loud?.release() }; loud = null
        runCatching { bass?.release() }; bass = null
        runCatching { virt?.release() }; virt = null
        runCatching { dyn?.release() }; dyn = null
    }

    // ───── حفظ/استعادة لكل جهاز خرج ─────
    fun serialize(): String =
        bands.joinToString(",") + "|" + loudness + "|" + bassStrength + "|" + virtStrength + "|" +
            balance + "|" + (if (mono) 1 else 0) + "|" + preAmpDb + "|" + (if (nightMode) 1 else 0)

    fun load(s: String?) {
        val p = s?.split("|")
        if (p == null || p.size < 8) {
            bands = List(5) { 0.5f }; loudness = 0f; bassStrength = 0f; virtStrength = 0f
            balance = 0f; mono = false; preAmpDb = 0f; nightMode = false
            return
        }
        val b = p[0].split(",").mapNotNull { it.toFloatOrNull() }
        bands = if (b.size == 5) b else List(5) { 0.5f }
        loudness = p[1].toFloatOrNull() ?: 0f
        bassStrength = p[2].toFloatOrNull() ?: 0f
        virtStrength = p[3].toFloatOrNull() ?: 0f
        balance = p[4].toFloatOrNull() ?: 0f
        mono = p[5] == "1"
        preAmpDb = p[6].toFloatOrNull() ?: 0f
        nightMode = p[7] == "1"
    }
}

/** مفتاح مسار الخرج الحالي: بلوتوث (باسم الجهاز) / سماعة سلكية / مكبر الهاتف. */
fun currentRouteKey(am: AudioManager): String {
    val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val bt = outs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == 26 /* TYPE_BLE_HEADSET */
    }
    if (bt != null) return "bt_" + (bt.productName?.toString() ?: "device").take(30).replace(Regex("[^\\p{L}\\p{N}]"), "_")
    val wired = outs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
    }
    if (wired != null) return "wired"
    return "speaker"
}

/** تشغيل/إيقاف بتدرّج صوتي قصير (≈150ms) بدل النقرة المفاجئة. */
fun softToggle(p: ExoPlayer, scope: CoroutineScope) {
    scope.launch {
        if (p.isPlaying) {
            for (i in 5 downTo 1) { p.volume = i / 6f; delay(25) }
            p.pause()
            p.volume = 1f
        } else {
            p.volume = 0.1f
            p.play()
            for (i in 1..6) { p.volume = (i / 6f).coerceAtLeast(0.1f); delay(25) }
            p.volume = 1f
        }
    }
}

/** اختبار سماعات: نغمة نظيفة في الشمال ثم في اليمين. */
fun playChannelTest() {
    Thread {
        runCatching {
            val rate = 44100
            val toneLen = (rate * 0.55).toInt()
            val gapLen = (rate * 0.2).toInt()
            val total = toneLen * 2 + gapLen
            val pcm = ShortArray(total * 2)
            fun tone(start: Int, ch: Int) {
                for (i in 0 until toneLen) {
                    val env = minOf(1f, i / 900f, (toneLen - i) / 900f)
                    val v = (sin(2.0 * PI * 440.0 * i / rate) * 9000 * env).toInt().toShort()
                    pcm[(start + i) * 2 + ch] = v
                }
            }
            tone(0, 0)
            tone(toneLen + gapLen, 1)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    PlatformAudioAttributes.Builder()
                        .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
                        .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((total * 1000L / rate) + 250)
            track.release()
        }
    }.start()
}
