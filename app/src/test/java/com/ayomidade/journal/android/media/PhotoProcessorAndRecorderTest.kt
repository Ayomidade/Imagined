package com.ayomidade.journal.android.media

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class PhotoProcessorAndRecorderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun photoProcessor_stripsExifMetadata() {
        val rawFile = File(tempFolder.root, "with_exif.jpg")
        val bmp = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.rgb(40, 90, 140))
        FileOutputStream(rawFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bmp.recycle()

        val exif = ExifInterface(rawFile.absolutePath)
        exif.setAttribute(ExifInterface.TAG_MAKE, "SecretCam")
        exif.setAttribute(ExifInterface.TAG_MODEL, "Model X")
        exif.setAttribute(ExifInterface.TAG_DATETIME, "2026:12:17 08:30:00")
        exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, "37/1,46/1,29/1")
        exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
        exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "122/1,25/1,10/1")
        exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "W")
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
        exif.saveAttributes()

        val processed = PhotoProcessor.processPhoto(openStream = { FileInputStream(rawFile) })
        assertTrue(processed.jpegBytes.isNotEmpty())
        assertTrue(processed.thumbnailBytes.isNotEmpty())
        // Rotated 90 degrees swaps 800x600 -> 600x800.
        assertEquals(600, processed.width)
        assertEquals(800, processed.height)

        val outExif = ExifInterface(ByteArrayInputStream(processed.jpegBytes))
        assertNull(outExif.getAttribute(ExifInterface.TAG_MAKE))
        assertNull(outExif.getAttribute(ExifInterface.TAG_MODEL))
        assertNull(outExif.getAttribute(ExifInterface.TAG_DATETIME))
        assertNull(outExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertNull(outExif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
        val outOrientation = outExif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_UNDEFINED,
        )
        assertTrue(
            outOrientation == ExifInterface.ORIENTATION_UNDEFINED ||
                outOrientation == ExifInterface.ORIENTATION_NORMAL,
        )
    }

    @Test
    fun photoProcessor_downscalesOversizedAndStaysUnder2Mb() {
        val rawBytes = ByteArrayOutputStream().use { out ->
            val bmp = Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.rgb(220, 180, 120))
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            bmp.recycle()
            out.toByteArray()
        }

        val processed = PhotoProcessor.processPhoto(openStream = { ByteArrayInputStream(rawBytes) })
        assertTrue("Expected width <= 2048, was ${processed.width}", processed.width <= 2048)
        assertTrue("Expected height <= 2048, was ${processed.height}", processed.height <= 2048)
        assertTrue(
            "Expected jpeg <= 2 MB, was ${processed.jpegBytes.size}",
            processed.jpegBytes.size.toLong() <= MediaLimits.MAX_PHOTO_BYTES,
        )
        assertEquals(64, processed.sha256.length)
    }

    @Test
    fun photoProcessor_unreadableBytesThrowsUnreadablePhoto() {
        val invalidInputs = listOf<() -> java.io.InputStream?>(
            { ByteArrayInputStream("not-an-image".toByteArray()) },
            { ByteArrayInputStream(ByteArray(0)) },
            { null },
        )
        for (input in invalidInputs) {
            try {
                PhotoProcessor.processPhoto(openStream = input)
                fail("Expected MediaException.UnreadablePhoto")
            } catch (_: MediaException.UnreadablePhoto) {
                // Expected.
            }
        }
    }

    @Test
    fun voiceRecorder_warnsAt5500ExcludesPausedTimeAndAutoStopsAt6000() {
        val store = createIsolatedMediaStore()
        val clock = AtomicLong(10_000L)
        val fakeBackend = FakeRecorderBackend()
        val controller = VoiceNoteRecorderController(
            mediaStore = store,
            backendFactory = { fakeBackend },
            elapsedRealtimeProvider = clock::get,
            requestAudioFocus = { true },
            abandonAudioFocus = {},
        )

        assertTrue(controller.start())
        assertTrue(controller.state.value is RecordingState.Active)

        // Advance 30 minutes -> no warning yet.
        clock.addAndGet(30L * 60_000L)
        controller.tick()
        val at30m = controller.state.value as RecordingState.Active
        assertEquals(30L * 60_000L, at30m.elapsedMs)
        assertFalse(at30m.isWarning)
        assertFalse(at30m.isPaused)

        // Pause for 10 minutes; paused time must NOT count toward elapsed time.
        controller.pause()
        clock.addAndGet(10L * 60_000L)
        controller.tick()
        val paused = controller.state.value as RecordingState.Active
        assertTrue(paused.isPaused)
        assertEquals(30L * 60_000L, paused.elapsedMs)

        // Resume and advance 25 minutes -> total active = 55:00, warning triggers.
        controller.resume()
        clock.addAndGet(25L * 60_000L)
        controller.tick()
        val at55m = controller.state.value as RecordingState.Active
        assertFalse(at55m.isPaused)
        assertEquals(MediaLimits.AUDIO_WARNING_DURATION_MS, at55m.elapsedMs)
        assertTrue(at55m.isWarning)

        // Advance 5 more minutes -> total active = 60:00, auto-stops and saves.
        clock.addAndGet(5L * 60_000L)
        controller.tick()
        val completed = controller.state.value as RecordingState.Completed
        assertEquals(MediaLimits.MAX_AUDIO_DURATION_MS, completed.durationMs)
        assertTrue(completed.reachedLimit)
        assertFalse(completed.wasInterrupted)
        assertTrue(completed.file.exists())
        assertTrue(fakeBackend.stopped)
        assertTrue(fakeBackend.released)
    }

    @Test
    fun voiceRecorder_backgroundInterruptionStopsAndSaves() {
        val store = createIsolatedMediaStore()
        val clock = AtomicLong(1_000L)
        val fakeBackend = FakeRecorderBackend()
        val controller = VoiceNoteRecorderController(
            mediaStore = store,
            backendFactory = { fakeBackend },
            elapsedRealtimeProvider = clock::get,
            requestAudioFocus = { true },
            abandonAudioFocus = {},
        )

        assertTrue(controller.start())
        clock.addAndGet(12_500L)
        controller.handleBackgroundInterruption()

        val completed = controller.state.value as RecordingState.Completed
        assertEquals(12_500L, completed.durationMs)
        assertTrue(completed.wasInterrupted)
        assertFalse(completed.reachedLimit)
        assertTrue(completed.file.exists())
    }

    private fun createIsolatedMediaStore(): MediaStore {
        val noBackup = tempFolder.newFolder("nobackup_${System.nanoTime()}")
        val cache = tempFolder.newFolder("cache_${System.nanoTime()}")
        val wrappedContext = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val keyManager = MediaKeyManager(
            context = wrappedContext,
            wrapKey = { plain, _ -> plain.copyOf() },
            unwrapKey = { payload, _ -> payload.copyOf() },
        )
        return MediaStore(
            context = wrappedContext,
            keyManager = keyManager,
            freeSpaceProvider = { 2L * 1024L * 1024L * 1024L },
        )
    }

    private class FakeRecorderBackend : RecorderBackend {
        var stopped = false
        var released = false
        private var outputFile: File? = null

        override fun start(outputFile: File) {
            this.outputFile = outputFile
            outputFile.writeBytes(ByteArray(1024) { 0x11 })
        }

        override fun pause() = Unit
        override fun resume() = Unit

        override fun stop() {
            stopped = true
            outputFile?.appendBytes(ByteArray(512) { 0x22 })
        }

        override fun release() {
            released = true
        }

        override fun maxAmplitude(): Int = 12_000
    }
}
