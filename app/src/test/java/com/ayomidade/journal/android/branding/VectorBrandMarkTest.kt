package com.ayomidade.journal.android.branding

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.DefaultAvatar
import com.ayomidade.journal.android.media.ProfilePictureProcessor
import com.ayomidade.journal.android.reminders.NotificationBranding
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VectorBrandMarkTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        NotificationBranding.clearCache()
    }

    @After
    fun tearDown() {
        NotificationBranding.clearCache()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun allBrandVectorDrawables_loadCleanly() {
        val drawableIds = listOf(
            R.drawable.ic_launcher_background,
            R.drawable.ic_launcher_foreground,
            R.drawable.ic_launcher_monochrome,
            R.drawable.ic_splash_mark,
            R.drawable.ic_notification_velora,
            R.drawable.ic_velora_mark,
        )
        for (resId in drawableIds) {
            val drawable = ContextCompat.getDrawable(app, resId)
            assertNotNull("Expected drawable resource $resId to load", drawable)
            assertTrue("Expected positive intrinsic width for $resId", drawable!!.intrinsicWidth > 0)
            assertTrue("Expected positive intrinsic height for $resId", drawable.intrinsicHeight > 0)
        }
        assertEquals(R.drawable.ic_velora_mark, DefaultAvatar.ICON_DRAWABLE_RES)
    }

    @Test
    fun adaptiveLauncherIcons_includeBackgroundForegroundAndMonochromeLayers() {
        val root = findRepoRoot()
        for (fileName in listOf("ic_launcher.xml", "ic_launcher_round.xml")) {
            val xml = File(root, "app/src/main/res/mipmap-anydpi/$fileName").readText()
            assertTrue("Missing background in $fileName", xml.contains("@drawable/ic_launcher_background"))
            assertTrue("Missing foreground in $fileName", xml.contains("@drawable/ic_launcher_foreground"))
            assertTrue("Missing monochrome in $fileName", xml.contains("@drawable/ic_launcher_monochrome"))
        }

        val adaptive = ContextCompat.getDrawable(app, R.mipmap.ic_launcher) as? AdaptiveIconDrawable
        assertNotNull("Expected ic_launcher to be an AdaptiveIconDrawable", adaptive)
        assertNotNull(adaptive!!.background)
        assertNotNull(adaptive.foreground)
        assertNotNull(adaptive.monochrome)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun notificationBrandingAndShortcutFallback_renderCircularVectorMark() {
        val standard = NotificationBranding.getLargeIcon(app, isLiteMode = false)
        assertNotNull(standard)
        assertEquals(NotificationBranding.STANDARD_SIZE_PX, standard!!.width)
        assertEquals(NotificationBranding.STANDARD_SIZE_PX, standard.height)
        assertEquals(0, Color.alpha(standard.getPixel(0, 0)))
        assertEquals(255, Color.alpha(standard.getPixel(standard.width / 2, standard.height / 2)))

        val lite = NotificationBranding.getLargeIcon(app, isLiteMode = true)
        assertNotNull(lite)
        assertEquals(NotificationBranding.LITE_SIZE_PX, lite!!.width)
        assertEquals(NotificationBranding.LITE_SIZE_PX, lite.height)
        assertEquals(0, Color.alpha(lite.getPixel(0, 0)))
        assertEquals(255, Color.alpha(lite.getPixel(lite.width / 2, lite.height / 2)))

        val shortcutBitmap = DefaultAvatar.renderDefaultMarkBitmap(app, ProfilePictureProcessor.OUTPUT_SIZE_PX)
        assertNotNull("Expected vector shortcut fallback bitmap", shortcutBitmap)
        assertEquals(ProfilePictureProcessor.OUTPUT_SIZE_PX, shortcutBitmap!!.width)
        assertEquals(ProfilePictureProcessor.OUTPUT_SIZE_PX, shortcutBitmap.height)
        assertEquals(255, Color.alpha(shortcutBitmap.getPixel(shortcutBitmap.width / 2, shortcutBitmap.height / 2)))
        shortcutBitmap.recycle()
    }

    @Test
    fun personalPortraitAssetsAndReferences_areRemoved() {
        val root = findRepoRoot()
        val deletedAssets = listOf(
            "app/src/main/res/drawable-nodpi/velora_portrait.webp",
            "app/src/main/res/drawable-nodpi/velora_icon_foreground.webp",
            "app/src/main/res/drawable-nodpi/velora_splash_portrait.webp",
        )
        for (path in deletedAssets) {
            assertFalse("Deleted asset still exists: $path", File(root, path).exists())
        }

        val forbidden = listOf(
            "velora_portrait",
            "velora_icon_foreground",
            "velora_splash_portrait",
            "VeloraPortraitAvatar",
            "PORTRAIT_DRAWABLE_RES",
            "brand_portrait_cd",
            "Show my portrait in notifications",
        )
        val srcRoot = File(root, "app/src/main")
        val hits = mutableListOf<String>()
        srcRoot.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val text = file.readText()
                for (token in forbidden) {
                    if (text.contains(token)) {
                        hits.add("${file.relativeTo(root).invariantSeparatorsPath}: $token")
                    }
                }
            }
        assertTrue("Unexpected portrait references found: $hits", hits.isEmpty())
    }

    @Test
    fun notificationToggleString_usesPictureWording() {
        assertEquals(
            "Show my picture in notifications",
            app.getString(R.string.reminders_portrait_toggle_title),
        )
        assertEquals(
            "The picture is a decoration. Notifications never show your journal.",
            app.getString(R.string.reminders_portrait_toggle_subtitle),
        )
    }

    private fun findRepoRoot(): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            if (File(dir, "gradle/libs.versions.toml").isFile && File(dir, "app/build.gradle.kts").isFile) {
                return dir
            }
            dir = dir.parentFile
        }
        error("Could not locate repository root")
    }
}
