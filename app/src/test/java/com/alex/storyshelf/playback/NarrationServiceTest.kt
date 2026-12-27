package com.alex.storyshelf.playback

import android.app.*
import android.content.*
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.*
import com.alex.storyshelf.BuildConfig
import com.alex.storyshelf.data.Library
import com.alex.storyshelf.domain.*
import com.alex.storyshelf.speech.*
import com.alex.storyshelf.ui.ReadingTypeface
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.util.ReflectionHelpers
import org.robolectric.shadow.api.Shadow
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Test double only for the platform media binder, not the service/control logic. */
@Implements(MediaSession::class)
class SessionShadow {
    var callback: MediaSession.Callback? = null
    var state: PlaybackState? = null
    @JvmField var metadata: MediaMetadata? = null
    @JvmField var active = false
    @Implementation fun __constructor__(context: Context, tag: String) {}
    @Implementation fun setFlags(flags: Int) {}
    @Implementation fun setCallback(value: MediaSession.Callback?, handler: Handler?) { callback = value }
    @Implementation fun setSessionActivity(value: PendingIntent?) {}
    @Implementation fun setActive(value: Boolean) { active = value }
    @Implementation fun isActive(): Boolean = active
    @Implementation fun setPlaybackState(value: PlaybackState?) { state = value }
    @Implementation fun setMetadata(value: MediaMetadata?) { metadata = value }
    @Implementation fun getSessionToken(): MediaSession.Token {
        val parcel = Parcel.obtain()
        return try {
            if (Build.VERSION.SDK_INT >= 29) parcel.writeInt(android.os.Process.myUid())
            parcel.writeStrongBinder(Binder()); parcel.setDataPosition(0)
            MediaSession.Token.CREATOR.createFromParcel(parcel)
        } finally { parcel.recycle() }
    }
    @Implementation fun release() { active = false }
}

class GateNarrator : Narrator {
    val finish = CountDownLatch(1)
    override fun warm() = 54
    override fun generate(text: String, voice: Int, speed: Float): Pcm {
        finish.await(10, TimeUnit.SECONDS)
        return Pcm(24000, ShortArray(240))
    }
    override fun close() { finish.countDown() }
}
class TestNarrationService : NarrationService() {
    val fake = GateNarrator()
    override fun createNarrator(): Narrator = fake
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], shadows = [SessionShadow::class])
@LooperMode(LooperMode.Mode.PAUSED)
class NarrationServiceTest {
    private lateinit var service: TestNarrationService
    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        // Android grants this merged-manifest signature permission to the app itself.
        Shadows.shadowOf(app).grantPermissions(app.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        service = Robolectric.buildService(TestNarrationService::class.java).create().get()
        await { !service.controller.state.value.busy && service.controller.state.value.voiceCount == 54 }
        service.controller.open(Book("two", "A book", "An author", listOf(Chapter("One", "First page."), Chapter("Two", "Another page."))))
    }
    @After fun tearDown() {
        if (!::service.isInitialized) return
        service.fake.finish.countDown()
        service.onDestroy()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
    private fun await(check: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (!check()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (System.nanoTime() > deadline) error("Timed out waiting for controller")
            Thread.sleep(5)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
    private fun command(action: String) {
        service.onStartCommand(Intent(service, NarrationService::class.java).setAction(action), 0, 1)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
    private fun session(): SessionShadow {
        val actual: MediaSession = ReflectionHelpers.getField(service, "session")
        return Shadow.extract(actual)
    }
    private fun lock(): PowerManager.WakeLock = ReflectionHelpers.getField(service, "cpu")

    @Test fun bookOverridesCanResetIndependentlyAndKeepSavedPositionAndBookmark() {
        val app = RuntimeEnvironment.getApplication()
        val controller = service.controller
        val book = requireNotNull(controller.state.value.book)
        val global = controller.state.value.options.copy(typeface = ReadingTypeface.MONO, lineSpacing = 1.8f,
            defaultVoice = 1, defaultSpeed = 1.3f, defaultCadence = Cadence.BEDTIME)
        controller.options(global)
        controller.font(28f)
        val position = Position(1, 3)
        controller.seek(position)
        controller.bookmark(book, "Keep my place")
        val library = Library(app)
        val overrides = library.details(book).copy(readingTypeface = "SANS", readingFont = 24f,
            readingSpacing = 1.4f, readingMargin = 20f, readingHighlight = false, voice = 1003,
            speed = 0.8f, cadence = Cadence.BASELINE, paragraphPauseMs = 100, chapterPauseMs = 500,
            pronunciation = "Aoede = ay-ee-dee")
        controller.bookNarration(book, overrides)
        assertEquals(overrides, library.details(book))
        assertEquals(1003, controller.state.value.voice)
        assertEquals(0.8f, controller.state.value.speed, 0f)

        controller.resetBookReading(book)
        val resetReading = overrides.copy(readingTypeface = null, readingFont = null,
            readingSpacing = null, readingMargin = null, readingHighlight = null)
        assertEquals(resetReading, library.details(book))
        controller.resetBookNarration(book)
        val resetAll = resetReading.copy(voice = null, speed = null, cadence = null,
            paragraphPauseMs = null, chapterPauseMs = null)
        assertEquals(resetAll, library.details(book))
        assertEquals(resetAll, controller.state.value.details[book.id])
        assertEquals(1, controller.state.value.voice)
        assertEquals(1.3f, controller.state.value.speed, 0f)
        assertEquals(global, controller.state.value.options)
        assertEquals(position, library.position(book))
        assertEquals(position, resetAll.bookmarks.single().position)
        val persisted = app.getSharedPreferences("reader-settings", Context.MODE_PRIVATE)
        assertEquals("BEDTIME", persisted.getString("cadence", null))
        assertEquals("MONO", persisted.getString("typeface", null))
        assertEquals(28f, persisted.getFloat("font", 0f), 0f)
    }

    @Test fun diagnosticExportIncludesLegacyRecordAndCurrentSchema() {
        val app = RuntimeEnvironment.getApplication()
        File(app.filesDir, "storyshelf-diagnostics.txt").writeText(
            "2026-12-03T05:48:26Z | Kokoro · GPU requested | Position changed | session ms=19207 first PCM ms=null underruns=2\n"
        )
        val export = File(app.cacheDir, DiagnosticFormat.filename())
        service.controller.exportDiagnostics(Uri.fromFile(export))
        await { !service.controller.state.value.busy }
        val text = export.readText()
        assertTrue(text.contains("Export schema: 4"))
        assertTrue(text.contains("App: ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"))
        assertTrue(text.contains("SESSION HISTORY (1 records; oldest first)"))
        assertTrue(text.contains("  session ms: 19207"))
        assertTrue(text.contains("  first PCM ms: unavailable"))
        assertTrue(text.contains("  underruns: 2"))
    }

    @Test fun playPromotesWithMediaMetadataAndPauseReleasesCpu() {
        command(NarrationService.PLAY)
        assertTrue(service.controller.state.value.playing)
        assertFalse(Shadows.shadowOf(service).isForegroundStopped)
        if (Build.VERSION.SDK_INT >= 29) assertEquals(android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK, service.foregroundServiceType)
        assertTrue(lock().isHeld)
        val n = Shadows.shadowOf(service).lastForegroundNotification
        assertEquals(Notification.CATEGORY_TRANSPORT, n.category)
        assertNotNull(n.extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION))
        assertEquals("A book", session().metadata?.getString(MediaMetadata.METADATA_KEY_TITLE))
        command(NarrationService.PAUSE)
        assertFalse(service.controller.state.value.playing)
        assertTrue(Shadows.shadowOf(service).isForegroundStopped)
        assertFalse(lock().isHeld)
        assertEquals(PlaybackState.STATE_PAUSED, session().state?.state)
    }
    @Test fun unbindingAndRemovingTaskDoNotStopActiveNarration() {
        command(NarrationService.PLAY)
        service.onUnbind(Intent())
        service.onTaskRemoved(Intent())
        assertTrue(service.controller.state.value.playing)
        assertFalse(Shadows.shadowOf(service).isStoppedBySelf)
        val binder = service.onBind(Intent()) as NarrationService.LocalBinder
        assertSame(service.controller, binder.service.controller)
    }
    @Test fun shelfAndOtherBookKeepTheActiveMediaSession() {
        command(NarrationService.PLAY)
        service.controller.shelf()
        assertTrue(service.controller.state.value.playing)
        assertNull(service.controller.state.value.viewing)
        val other = Book("other", "Other title", "", listOf(Chapter("First", "Some words.")))
        service.controller.open(other)
        service.controller.seekViewed(Position(0, 5))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val state = service.controller.state.value
        assertEquals("two", state.book?.id)
        assertEquals(other, state.viewing)
        assertEquals(Position(0, 5), state.viewingPosition)
        assertTrue(state.playing)
        assertEquals("A book", session().metadata?.getString(MediaMetadata.METADATA_KEY_TITLE))
    }

    @Test fun mediaSessionButtonsUseSameControllerAndChapterPosition() {
        command(NarrationService.PLAY)
        session().callback!!.onSkipToNext()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, service.controller.state.value.position.chapter)
        assertTrue(service.controller.state.value.playing)
        session().callback!!.onPause()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(service.controller.state.value.playing)
        session().callback!!.onPlay()
        val app = RuntimeEnvironment.getApplication()
        val intent = Shadows.shadowOf(app).nextStartedService
        assertEquals(NarrationService.PLAY, intent.action)
        service.onStartCommand(intent, 0, 2)
        assertTrue(service.controller.state.value.playing)
    }
    @Test fun headphoneDisconnectPausesAndStopRemovesNotification() {
        command(NarrationService.PLAY)
        service.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(service.controller.state.value.playing)
        assertFalse(lock().isHeld)
        command(NarrationService.STOP)
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf)
        assertTrue(Shadows.shadowOf(service).notificationShouldRemoved)
    }
    @Test fun playWithoutSelectedBookDoesNotKeepForegroundOrCpu() {
        service.controller.shelf()
        command(NarrationService.PLAY)
        assertFalse(service.controller.state.value.playing)
        assertFalse(lock().isHeld)
        assertTrue(Shadows.shadowOf(service).isForegroundStopped)
    }
}
