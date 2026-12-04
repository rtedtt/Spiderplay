package com.rtedtt.spiderplay

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import kotlin.math.abs

/**
 * مؤثرات صوتية كسولة (Lazy) — إصلاح صمت البلوتوث A2DP.
 * السبب القديم: إنشاء Equalizer/LoudnessEnhancer وتفعيلهما تلقائياً على جلسة الصوت حتى والقيم "مسطّحة"
 * يُلغي الـ hardware offload على A2DP فيصمت الصوت على السماعات.
 * الآن: لا يُنشأ أي مؤثر إلا إذا حرّك المستخدم شريطاً بعيداً عن الوضع الافتراضي، ويُفرَّغ ويُحرَّر فور عودته للمسطّح.
 */
class AudioFx {
    private var sessionId = 0
    private var eq: Equalizer? = null
    private var loud: LoudnessEnhancer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null

    var bands: List<Float> = List(5) { 0.5f }
    var loudness: Float = 0f
    var bassStrength: Float = 0f
    var virtStrength: Float = 0f

    val isFlat: Boolean
        get() = bands.all { abs(it - 0.5f) < 0.02f } && loudness <= 0.01f && bassStrength <= 0.01f && virtStrength <= 0.01f

    /** يُستدعى عند تغيّر جلسة الصوت أو الجهاز: يحرّر القديم ويعيد بناء ما هو مفعّل فقط. */
    fun bindSession(id: Int) {
        if (id != sessionId) {
            releaseAll()
            sessionId = id
        }
        apply()
    }

    fun apply() {
        val sid = sessionId
        if (sid == 0) return
        // المعادل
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
        // رفع الصوت
        runCatching {
            if (loudness <= 0.01f) {
                loud?.let { it.enabled = false; it.release() }; loud = null
            } else {
                val l = loud ?: LoudnessEnhancer(sid).also { loud = it }
                l.setTargetGain((loudness * 1500).toInt())
                l.enabled = true
            }
        }
        // تعزيز البيز
        runCatching {
            if (bassStrength <= 0.01f) {
                bass?.let { it.enabled = false; it.release() }; bass = null
            } else {
                val b = bass ?: BassBoost(0, sid).also { bass = it }
                if (b.strengthSupported) b.setStrength((bassStrength * 1000).toInt().toShort())
                b.enabled = true
            }
        }
        // المجسّم 3D
        runCatching {
            if (virtStrength <= 0.01f) {
                virt?.let { it.enabled = false; it.release() }; virt = null
            } else {
                val v = virt ?: Virtualizer(0, sid).also { virt = it }
                if (v.strengthSupported) v.setStrength((virtStrength * 1000).toInt().toShort())
                v.enabled = true
            }
        }
    }

    /** "إعادة ضبط مخرج الصوت": صفّر كل شيء وحرّر المؤثرات لعودة الصوت النقي للعتاد. */
    fun resetAll() {
        bands = List(5) { 0.5f }
        loudness = 0f; bassStrength = 0f; virtStrength = 0f
        releaseAll()
    }

    fun releaseAll() {
        runCatching { eq?.release() }; eq = null
        runCatching { loud?.release() }; loud = null
        runCatching { bass?.release() }; bass = null
        runCatching { virt?.release() }; virt = null
    }
}
