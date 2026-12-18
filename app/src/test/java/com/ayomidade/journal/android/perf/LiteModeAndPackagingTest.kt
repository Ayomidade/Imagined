package com.ayomidade.journal.android.perf

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.security.BiometricAvailability
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.ui.components.PinDotsIndicator
import com.ayomidade.journal.android.ui.components.PinKeypad
import com.ayomidade.journal.android.ui.lock.AdaptivePinScaffold
import com.ayomidade.journal.android.ui.settings.SettingsScreen
import com.ayomidade.journal.android.ui.theme.LocalLiteMode
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.VeloraTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36], qualifiers = "w480dp-h640dp-mdpi")
class LiteModeAndPackagingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun devicePerformance_detectsLowRamAndSizesCacheSafely() {
        assertTrue(DevicePerformance.isLowRamDevice(systemIsLowRam = true, memoryClassMb = 512))
        assertTrue(DevicePerformance.isLowRamDevice(systemIsLowRam = false, memoryClassMb = 128))
        assertTrue(DevicePerformance.isLowRamDevice(systemIsLowRam = false, memoryClassMb = DevicePerformance.LOW_MEMORY_CLASS_MB))
        assertFalse(DevicePerformance.isLowRamDevice(systemIsLowRam = false, memoryClassMb = 256))
        assertFalse(DevicePerformance.isLowRamDevice(systemIsLowRam = false, memoryClassMb = 0))

        // Auto-resolve follows device unless overridden explicitly.
        assertTrue(DevicePerformance.resolveLiteMode(userOverride = null, systemIsLowRam = true, memoryClassMb = 512))
        assertFalse(DevicePerformance.resolveLiteMode(userOverride = null, systemIsLowRam = false, memoryClassMb = 512))
        assertFalse(DevicePerformance.resolveLiteMode(userOverride = false, systemIsLowRam = true, memoryClassMb = 128))
        assertTrue(DevicePerformance.resolveLiteMode(userOverride = true, systemIsLowRam = false, memoryClassMb = 512))

        // Cache sizing: Lite is always smaller than Standard and respects min/max clamps.
        val std64 = DevicePerformance.computeThumbnailCacheBytes(64, isLiteMode = false)
        val lite64 = DevicePerformance.computeThumbnailCacheBytes(64, isLiteMode = true)
        assertEquals(8 * 1024 * 1024, std64)
        assertEquals(4 * 1024 * 1024, lite64)
        assertTrue(lite64 < std64)

        assertEquals(DevicePerformance.STANDARD_MIN_CACHE_BYTES, DevicePerformance.computeThumbnailCacheBytes(16, isLiteMode = false))
        assertEquals(DevicePerformance.LITE_MIN_CACHE_BYTES, DevicePerformance.computeThumbnailCacheBytes(16, isLiteMode = true))
        assertEquals(DevicePerformance.STANDARD_MAX_CACHE_BYTES, DevicePerformance.computeThumbnailCacheBytes(512, isLiteMode = false))
        assertEquals(DevicePerformance.LITE_MAX_CACHE_BYTES, DevicePerformance.computeThumbnailCacheBytes(512, isLiteMode = true))

        assertEquals(256, DevicePerformance.thumbnailMaxEdgePx(isLiteMode = true))
        assertEquals(512, DevicePerformance.thumbnailMaxEdgePx(isLiteMode = false))
    }

    @Test
    fun mediaBitmapCache_togglingLiteModeResizesCache() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyManager = MediaKeyManager(
            context = context,
            wrapKey = { plain, _ -> plain.copyOf() },
            unwrapKey = { payload, _ -> payload.copyOf() },
        )
        val mediaStore = MediaStore(context, keyManager)
        val standardLimit = DevicePerformance.computeThumbnailCacheBytes(256, isLiteMode = false)
        val liteLimit = DevicePerformance.computeThumbnailCacheBytes(256, isLiteMode = true)

        val cache = MediaBitmapCache(
            mediaStore = mediaStore,
            ioDispatcher = Dispatchers.Unconfined,
            maxCacheBytes = standardLimit,
            memoryClassMb = 256,
            initialLiteMode = false,
        )
        assertFalse(cache.isLiteMode)
        assertEquals(standardLimit, cache.maxCacheBytes)

        cache.setLiteMode(true)
        assertTrue(cache.isLiteMode)
        assertEquals(liteLimit, cache.maxCacheBytes)
        assertTrue(cache.maxCacheBytes < standardLimit)

        cache.setLiteMode(false)
        assertFalse(cache.isLiteMode)
        assertEquals(standardLimit, cache.maxCacheBytes)
    }

    @Test
    fun pinHasher_calibrationRespectsFloorCeilingAndOneSecondCap() {
        var slowNs = 0L
        val slowHasher = PinHasher(
            targetDurationMs = 300L,
            probeIterations = 2_000,
            nanoTimeProvider = {
                val now = slowNs
                slowNs += 500_000_000L
                now
            },
        )
        assertEquals(PinHasher.DEFAULT_MIN_ITERATIONS, slowHasher.calibrateIterations())
        assertTrue(slowHasher.calibrateIterations() >= 120_000)

        var fastNs = 0L
        val fastHasher = PinHasher(
            targetDurationMs = 300L,
            probeIterations = 2_000,
            nanoTimeProvider = {
                val now = fastNs
                fastNs += 1_000_000L
                now
            },
        )
        assertEquals(PinHasher.DEFAULT_MAX_ITERATIONS, fastHasher.calibrateIterations())

        var capNs = 0L
        val cappedHasher = PinHasher(
            targetDurationMs = 5_000L,
            probeIterations = 2_000,
            nanoTimeProvider = {
                val now = capNs
                capNs += 10_000_000L
                now
            },
        )
        // 2_000 iterations in 10 ms => 200_000 iterations in 1_000 ms (capped at DEFAULT_MAX_UNLOCK_DURATION_MS).
        assertEquals(200_000, cappedHasher.calibrateIterations())
    }

    @Test
    fun pinScaffold_fits320dpPortraitWith48dpTargets() {
        var observedLite = false
        var observedReducedMotion = false

        composeRule.setContent {
            VeloraTheme(darkTheme = true, liteMode = true) {
                observedLite = LocalLiteMode.current
                observedReducedMotion = LocalReducedMotion.current
                Box(modifier = Modifier.size(width = 320.dp, height = 480.dp)) {
                    AdaptivePinScaffold(
                        applyTopSafePadding = false,
                        header = {
                            Text("Unlock")
                            PinDotsIndicator(enteredLength = 2)
                        },
                        keypad = { keySize ->
                            PinKeypad(
                                onDigit = {},
                                onBackspace = {},
                                keySize = keySize,
                            )
                        },
                    )
                }
            }
        }

        assertTrue(observedLite)
        assertTrue(observedReducedMotion)

        for (tag in listOf("pin_key_1", "pin_key_3", "pin_key_0", "pin_key_backspace")) {
            val node = composeRule.onNodeWithTag(tag)
            node.assertIsDisplayed()
            node.assertWidthIsAtLeast(48.dp)
            node.assertHeightIsAtLeast(48.dp)
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("$tag clipped beyond 320dp right edge: $bounds", bounds.right <= 320.dp)
        }
    }

    @Test
    fun pinScaffold_fits480x320LandscapeWith48dpTargets() {
        composeRule.setContent {
            VeloraTheme(darkTheme = false, liteMode = true) {
                Box(modifier = Modifier.size(width = 480.dp, height = 320.dp)) {
                    AdaptivePinScaffold(
                        applyTopSafePadding = false,
                        header = {
                            Text("Unlock")
                            PinDotsIndicator(enteredLength = 1)
                        },
                        keypad = { keySize ->
                            PinKeypad(
                                onDigit = {},
                                onBackspace = {},
                                keySize = keySize,
                            )
                        },
                    )
                }
            }
        }

        for (tag in listOf("pin_key_1", "pin_key_0", "pin_key_backspace")) {
            val node = composeRule.onNodeWithTag(tag)
            node.assertIsDisplayed()
            node.assertWidthIsAtLeast(48.dp)
            node.assertHeightIsAtLeast(48.dp)
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("$tag clipped beyond 480dp right edge: $bounds", bounds.right <= 480.dp)
        }
    }

    @Test
    fun settingsScreen_fits320dpWidthAndExposesLanguageAndLiteMode() {
        composeRule.setContent {
            VeloraTheme(darkTheme = false, liteMode = true) {
                Box(modifier = Modifier.size(width = 320.dp, height = 480.dp)) {
                    SettingsScreen(
                        settings = UserSettings(),
                        currentEntryCount = 4,
                        attachmentCount = 1,
                        usedMediaBytes = 1024L,
                        freeSpaceBytes = 50L * 1024L * 1024L,
                        hasSafetySnapshot = false,
                        biometricAvailability = BiometricAvailability.UNAVAILABLE,
                        isWideLayout = false,
                        onBackupNow = {},
                        onRestoreFromBackup = {},
                        onUndoRestore = {},
                        onDeleteSafetySnapshot = {},
                        onToggleBiometric = {},
                        onChangePin = {},
                        onToggleAllowScreenshots = {},
                        onLockNow = {},
                        onSelectThemeMode = {},
                        onToggleDynamicColor = {},
                        onSelectWeekStart = {},
                        onOpenTags = {},
                        effectiveLiteMode = true,
                        isLowRamDevice = true,
                    )
                }
            }
        }

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_language_row"))
        val langNode = composeRule.onNodeWithTag("settings_language_row")
        langNode.assertIsDisplayed()
        assertTrue(langNode.getUnclippedBoundsInRoot().width <= 320.dp)

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_lite_mode_switch"))
        val liteNode = composeRule.onNodeWithTag("settings_lite_mode_switch")
        liteNode.assertIsDisplayed()
        assertTrue(liteNode.getUnclippedBoundsInRoot().width <= 320.dp)
    }

    @Test
    fun gradleAndCi_configureAbiSplitsSigningAndSqlCipherVerification() {
        val root = findRepoRoot()
        val gradleText = File(root, "app/build.gradle.kts").readText()
        assertTrue("Missing armeabi-v7a split", gradleText.contains("\"armeabi-v7a\""))
        assertTrue("Missing arm64-v8a split", gradleText.contains("\"arm64-v8a\""))
        assertTrue("Missing isUniversalApk", gradleText.contains("isUniversalApk = true"))
        assertTrue("Missing localeFilters", gradleText.contains("localeFilters"))
        assertTrue("Missing useLegacyPackaging", gradleText.contains("useLegacyPackaging = true"))

        val workflowText = File(root, ".github/workflows/android.yml").readText()
        assertTrue("CI missing -PabiSplits=true", workflowText.contains("-PabiSplits=true"))
        assertTrue("CI missing apksigner verification", workflowText.contains("apksigner"))
        assertTrue("CI missing armeabi-v7a check", workflowText.contains("armeabi-v7a"))
        assertTrue("CI missing arm64-v8a check", workflowText.contains("arm64-v8a"))
        assertTrue("CI missing universal APK check", workflowText.contains("universal"))
        assertTrue("CI missing libsqlcipher.so check", workflowText.contains("libsqlcipher.so"))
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
