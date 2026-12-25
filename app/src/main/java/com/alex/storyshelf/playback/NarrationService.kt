package com.alex.storyshelf.playback

import android.app.*
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.*
import androidx.core.content.ContextCompat
import com.alex.storyshelf.MainActivity
import com.alex.storyshelf.R
import com.alex.storyshelf.ui.ReaderState
import com.alex.storyshelf.speech.Narrator
import com.alex.storyshelf.speech.NarratorFactory
import kotlinx.coroutines.*

/** Foreground owner for the existing ZipVoice/AudioTrack pipeline. */
open class NarrationService : Service() {
    companion object {
        const val PLAY = "com.alex.storyshelf.PLAY"
        const val PAUSE = "com.alex.storyshelf.PAUSE"
        const val NEXT = "com.alex.storyshelf.NEXT"
        const val PREVIOUS = "com.alex.storyshelf.PREVIOUS"
        const val STOP = "com.alex.storyshelf.STOP"
        private const val CHANNEL = "storyshelf-narration"
        private const val NOTIFICATION = 1001
        fun command(context: Context, action: String) {
            ContextCompat.startForegroundService(context, Intent(context, NarrationService::class.java).setAction(action))
        }
    }
    inner class LocalBinder : Binder() { val service: NarrationService get() = this@NarrationService }
    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var controller: ReaderController
        private set
    private lateinit var session: MediaSession
    private lateinit var notifications: NotificationManager
    private lateinit var cpu: PowerManager.WakeLock
    private lateinit var openReader: PendingIntent
    private var foreground = false
    private var visibleNotification = false
    private var pendingPlay = false
    private var idleStop: Job? = null
    private var lastNotice: String? = null
    private var lastMetadata: String? = null

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Book narration", NotificationManager.IMPORTANCE_LOW))
        cpu = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:narration").apply { setReferenceCounted(false) }
        session = MediaSession(this, "StoryShelf narration")
        openReader = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        session.setSessionActivity(openReader)
        @Suppress("DEPRECATION")
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { command(this@NarrationService, PLAY) }
            override fun onPause() { pendingPlay = false; controller.pause() }
            override fun onStop() { stopNarration() }
            override fun onSkipToNext() { skip(1) }
            override fun onSkipToPrevious() { skip(-1) }
            override fun onRewind() { controller.jump(-15) }
            override fun onFastForward() { controller.jump(30) }
        }, Handler(Looper.getMainLooper()))
        controller = ReaderController(application, scope, { promote() }, createNarrator())
        scope.launch {
            controller.state.collect { state ->
                synchronize(state)
                if (pendingPlay && !state.busy) {
                    if (state.book == null || state.status == "Voice unavailable") {
                        pendingPlay = false; synchronize(state)
                    } else if (state.voiceCount > 0) {
                        pendingPlay = false; controller.play()
                    }
                }
            }
        }
        // Timed CPU lock is held only for active narration, including buffer generation.
        scope.launch {
            while (isActive) {
                if (controller.state.value.playing || pendingPlay) cpu.acquire(60_000L)
                else if (cpu.isHeld) cpu.release()
                delay(30_000L)
            }
        }
    }
    protected open fun createNarrator(): Narrator = NarratorFactory.create(application)
    override fun onBind(intent: Intent): IBinder = binder
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Notification/media actions are user initiated. Promote before audio focus on Android 15+.
        promote()
        when (intent?.action) {
            PLAY -> {
                val state = controller.state.value
                if (!state.busy && (state.book == null || state.status == "Voice unavailable")) {
                    pendingPlay = false; synchronize(state)
                } else if (state.busy || state.voiceCount == 0) { pendingPlay = true; synchronize(state) }
                else controller.play()
            }
            PAUSE -> { pendingPlay = false; controller.pause(); synchronize(controller.state.value) }
            NEXT -> skip(1)
            PREVIOUS -> skip(-1)
            STOP -> stopNarration()
            else -> { pendingPlay = false; controller.pause(); synchronize(controller.state.value) }
        }
        return START_NOT_STICKY
    }
    private fun skip(delta: Int) {
        val state = controller.state.value
        controller.chapter(state.position.chapter + delta)
        synchronize(controller.state.value)
    }
    private fun promote() {
        idleStop?.cancel()
        session.isActive = true
        val notification = notification(controller.state.value)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIFICATION, notification)
        foreground = true; visibleNotification = true
        cpu.acquire(60_000L)
    }
    // Every notification posted here is MediaStyle with our MediaSession token.
    // Media-session notifications are exempt from Android 13 POST_NOTIFICATIONS.
    @SuppressLint("NotificationPermission")
    private fun synchronize(s: ReaderState) {
        val active = s.playing || pendingPlay
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            (if (s.book != null) PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD else 0L) or
            (if (s.book != null && s.position.chapter > 0) PlaybackState.ACTION_SKIP_TO_PREVIOUS else 0L) or
            (if (s.book != null && s.position.chapter < s.book.chapters.lastIndex) PlaybackState.ACTION_SKIP_TO_NEXT else 0L)
        val platformState = when {
            pendingPlay || s.playing && (s.audioMs == null || s.status == "Buffering narration…") -> PlaybackState.STATE_BUFFERING
            s.playing -> PlaybackState.STATE_PLAYING
            s.book != null -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_STOPPED
        }
        session.setPlaybackState(PlaybackState.Builder().setActions(actions)
            .setState(platformState, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (active) 1f else 0f).build())
        val chapter = s.book?.chapters?.getOrNull(s.position.chapter)?.title.orEmpty()
        val metadataKey = "${s.book?.id}|$chapter"
        if (lastMetadata != metadataKey) {
            lastMetadata = metadataKey
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, s.book?.title ?: "StoryShelf")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, s.book?.author?.ifBlank { chapter } ?: "Offline narration")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, chapter)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, chapter).build())
        }
        if (active) {
            idleStop?.cancel()
            if (!foreground) promote()
        } else {
            if (foreground) { stopForeground(STOP_FOREGROUND_DETACH); foreground = false }
            if (cpu.isHeld) cpu.release()
            if (idleStop == null || idleStop?.isActive == false) idleStop = scope.launch { delay(10 * 60_000L); stopSelf() }
        }
        // Cursor telemetry arrives frequently: update notifications only when visible content changes.
        val key = "${s.book?.id}|$chapter|$active|${s.status}|${s.position.chapter}"
        if (visibleNotification && key != lastNotice) {
            lastNotice = key; notifications.notify(NOTIFICATION, notification(s))
        }
    }
    private fun actionIntent(action: String, request: Int): PendingIntent = PendingIntent.getForegroundService(
        this, request, Intent(this, NarrationService::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun notification(s: ReaderState): Notification {
        val actions = mutableListOf<Notification.Action>()
        if (s.book != null && s.position.chapter > 0) actions += Notification.Action.Builder(
            android.R.drawable.ic_media_previous, "Previous chapter", actionIntent(PREVIOUS, 3)).build()
        val toggle = actions.size
        val active = s.playing || pendingPlay
        actions += Notification.Action.Builder(if (active) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (active) "Pause" else "Play", actionIntent(if (active) PAUSE else PLAY, 1)).build()
        if (s.book != null && s.position.chapter < s.book.chapters.lastIndex) actions += Notification.Action.Builder(
            android.R.drawable.ic_media_next, "Next chapter", actionIntent(NEXT, 4)).build()
        val builder = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(s.book?.title ?: "StoryShelf")
            .setContentText(s.book?.chapters?.getOrNull(s.position.chapter)?.title ?: "Preparing offline narrator…")
            .setSubText(if (pendingPlay) "Preparing offline voice…" else s.status)
            .setContentIntent(openReader)
            .setDeleteIntent(actionIntent(STOP, 5))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(toggle))
            .setCategory(Notification.CATEGORY_TRANSPORT).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true).setShowWhen(false).setOngoing(active)
        actions.forEach { builder.addAction(it) }
        return builder.build()
    }
    private fun stopNarration() {
        pendingPlay = false; controller.pause(); visibleNotification = false
        session.isActive = false
        stopForeground(STOP_FOREGROUND_REMOVE); foreground = false
        notifications.cancel(NOTIFICATION)
        if (cpu.isHeld) cpu.release()
        stopSelf()
    }
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!controller.state.value.playing && !pendingPlay) stopNarration()
        super.onTaskRemoved(rootIntent)
    }
    override fun onDestroy() {
        pendingPlay = false; scope.cancel(); controller.close()
        session.isActive = false; session.release()
        stopForeground(STOP_FOREGROUND_REMOVE); notifications.cancel(NOTIFICATION)
        if (cpu.isHeld) cpu.release()
        super.onDestroy()
    }
}
