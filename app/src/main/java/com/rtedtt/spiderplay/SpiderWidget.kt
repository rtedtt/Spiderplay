package com.rtedtt.spiderplay

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors

/**
 * مشغل واحد لكل التطبيق (Singleton) — يعيش أطول من الـ Activity
 * حتى يشتغل الصوت بالخلفية والويدجت وإشعار التحكم.
 */
object PlayerHolder {
    private var player: ExoPlayer? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    @Volatile var currentTitle: String = ""
    @Volatile var currentSubtitle: String = ""

    fun peek(): ExoPlayer? = player

    /** يبدّل نوع المحتوى: موسيقى للصوت، أفلام للفيديو (يحسّن توجيه A2DP والـ offload). */
    fun applyContentType(p: ExoPlayer, isVideo: Boolean) {
        val type = if (isVideo) C.AUDIO_CONTENT_TYPE_MOVIE else C.AUDIO_CONTENT_TYPE_MUSIC
        if (p.audioAttributes.contentType == type) return
        p.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(type).build(), true
        )
    }

    // معالج قنوات (توازن/مونو/خفض Pre-Amp). يبقى غير فعّال عند القيم الافتراضية فلا يمس مسار A2DP.
    @androidx.annotation.OptIn(UnstableApi::class)
    private val mixer = ChannelMixingAudioProcessor().also { m ->
        for (n in 1..8) m.putChannelMixingMatrix(identityMatrix(n))
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun identityMatrix(n: Int): ChannelMixingMatrix {
        val c = FloatArray(n * n)
        for (i in 0 until n) c[i * n + i] = 1f
        return ChannelMixingMatrix(n, n, c)
    }

    /** يطبّق التوازن/المونو/الخفض على الصوت الستيريو (القنوات الأخرى تمر كما هي). */
    @androidx.annotation.OptIn(UnstableApi::class)
    fun applyChannelMix(balance: Float, mono: Boolean, preDb: Float) {
        val cut = if (preDb < 0f) Math.pow(10.0, preDb / 20.0).toFloat() else 1f
        val gl = (if (balance > 0f) 1f - balance else 1f) * cut
        val gr = (if (balance < 0f) 1f + balance else 1f) * cut
        val stereo = if (mono) {
            floatArrayOf(0.5f * gl, 0.5f * gr, 0.5f * gl, 0.5f * gr)
        } else {
            floatArrayOf(gl, 0f, 0f, gr)
        }
        mixer.putChannelMixingMatrix(ChannelMixingMatrix(2, 2, stereo))
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun get(context: Context): ExoPlayer {
        val app = context.applicationContext
        val renderers = object : DefaultRenderersFactory(app) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(mixer))
                .build()
        }
        return player ?: synchronized(this) {
            player ?: ExoPlayer.Builder(app, renderers)
                .setMediaSourceFactory(YouTubeAudioEngine.mediaSourceFactory(app))
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
                .also { p ->
                    player = p
                    p.addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) = SpiderWidget.refresh(app)
                        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                            currentTitle = mediaItem?.mediaMetadata?.title?.toString() ?: ""
                            currentSubtitle = mediaItem?.mediaMetadata?.artist?.toString() ?: ""
                            SpiderWidget.refresh(app)
                        }
                    })
                }
        }
    }

    /** يربط جلسة الميديا (إشعار + تحكم بالخلفية). */
    fun ensureService(context: Context) {
        val app = context.applicationContext
        if (controllerFuture != null) return
        runCatching {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            controllerFuture = MediaController.Builder(app, token).buildAsync()
            controllerFuture?.addListener({}, MoreExecutors.directExecutor())
        }
    }

    fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun next() {
        val p = player ?: return
        if (p.hasNextMediaItem()) p.seekToNextMediaItem() else if (p.mediaItemCount > 0) p.seekTo(0, 0L)
    }
}

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        session = MediaSession.Builder(this, PlayerHolder.get(this)).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = PlayerHolder.peek()
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.release()   // لا نُحرّر المشغل نفسه هنا
        session = null
        super.onDestroy()
    }
}

class SpiderWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, buildViews(context)) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PLAY_PAUSE -> {
                if (PlayerHolder.peek()?.mediaItemCount ?: 0 > 0) {
                    PlayerHolder.togglePlayPause()
                } else openApp(context, "last")
                refresh(context)
            }
            ACTION_NEXT -> {
                if (PlayerHolder.peek()?.mediaItemCount ?: 0 > 0) PlayerHolder.next() else openApp(context, "last")
                refresh(context)
            }
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.rtedtt.spiderplay.WIDGET_PLAY_PAUSE"
        const val ACTION_NEXT = "com.rtedtt.spiderplay.WIDGET_NEXT"

        private fun openApp(context: Context, shortcut: String) {
            val i = Intent(context, MainActivity::class.java).apply {
                putExtra("spider_shortcut", shortcut)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(i)
        }

        private fun pending(context: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, code,
                Intent(context, SpiderWidget::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        fun buildViews(context: Context): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_spiderplay)
            val p = PlayerHolder.peek()
            val title = PlayerHolder.currentTitle.ifBlank { context.getString(R.string.widget_idle_title) }
            val sub = PlayerHolder.currentSubtitle.ifBlank { "SpiderPlay" }
            v.setTextViewText(R.id.widget_title, title)
            v.setTextViewText(R.id.widget_subtitle, sub)
            v.setImageViewResource(
                R.id.widget_play,
                if (p?.isPlaying == true) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            v.setOnClickPendingIntent(R.id.widget_play, pending(context, ACTION_PLAY_PAUSE, 1))
            v.setOnClickPendingIntent(R.id.widget_next, pending(context, ACTION_NEXT, 2))
            val open = PendingIntent.getActivity(
                context, 3, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }

        fun refresh(context: Context) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, SpiderWidget::class.java))
                if (ids.isNotEmpty()) ids.forEach { mgr.updateAppWidget(it, buildViews(context)) }
            }
        }
    }
}
