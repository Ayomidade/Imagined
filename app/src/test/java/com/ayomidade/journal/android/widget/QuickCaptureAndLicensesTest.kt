package com.ayomidade.journal.android.widget

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.MainActivity
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.model.OpenSourceLicenses
import com.ayomidade.journal.android.reminders.ReminderContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class QuickCaptureAndLicensesTest {

    @Test
    fun quickCaptureWidget_buildsMinimalNewEntryRemoteViewsAndIntent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = QuickCaptureWidgetProvider.buildLaunchIntent(context)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(
            ReminderContract.DESTINATION_NEW_ENTRY,
            intent.getStringExtra(ReminderContract.EXTRA_DESTINATION),
        )

        val remoteViews = QuickCaptureWidgetProvider.buildRemoteViews(context)
        assertNotNull(remoteViews)
        assertEquals(R.layout.widget_quick_capture, remoteViews.layoutId)

        val inflated = LayoutInflater.from(context).inflate(R.layout.widget_quick_capture, FrameLayout(context), false)
        val label = inflated.findViewById<TextView>(R.id.widget_quick_capture_label)
        assertNotNull(label)
        assertEquals("New entry", label.text.toString())
    }

    @Test
    fun openSourceLicenses_coversEveryRuntimeDependencyFontAndSqlCipherNotice() {
        val root = findRepoRoot()
        val tomlText = File(root, "gradle/libs.versions.toml").readText()
        val gradleText = File(root, "app/build.gradle.kts").readText()

        val aliasToCoordinate = parseLibrariesFromToml(tomlText)
        val runtimeAliases = parseImplementationAliases(gradleText)
        assertTrue("Expected runtime implementation dependencies", runtimeAliases.isNotEmpty())

        val entries = OpenSourceLicenses.entries
        val byCoordinate = entries.associateBy { it.coordinate }
        assertEquals("Duplicate license coordinates found", entries.size, byCoordinate.size)

        for (entry in entries) {
            assertTrue("Blank name for ${entry.coordinate}", entry.name.isNotBlank())
            assertTrue("Blank version for ${entry.coordinate}", entry.version.isNotBlank())
            assertTrue("Blank license for ${entry.coordinate}", entry.licenseName.isNotBlank())
            assertTrue("Blank copyright for ${entry.coordinate}", entry.copyright.isNotBlank())
        }

        val missing = mutableListOf<String>()
        for (alias in runtimeAliases) {
            val coord = aliasToCoordinate[alias]
                ?: error("Could not resolve catalog alias '$alias' in gradle/libs.versions.toml")
            if (!byCoordinate.containsKey(coord)) {
                missing.add(coord)
            }
        }
        assertTrue("Missing runtime dependencies in OpenSourceLicenses: $missing", missing.isEmpty())

        assertTrue(byCoordinate.containsKey("org.jetbrains.kotlin:kotlin-stdlib"))
        assertTrue(byCoordinate.containsKey("font:inter"))
        assertTrue(byCoordinate.containsKey("font:lora"))
        assertTrue(byCoordinate.containsKey("font:space_grotesk"))

        val sqlCipher = byCoordinate["net.zetetic:sqlcipher-android"]
        assertNotNull(sqlCipher)
        val notice = sqlCipher!!.notice.orEmpty()
        assertTrue(notice.contains("BSD 3-Clause"))
        assertTrue(notice.contains("Zetetic LLC"))
        assertTrue(notice.contains("OpenSSL"))
    }

    private fun findRepoRoot(): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            if (File(dir, "gradle/libs.versions.toml").isFile && File(dir, "app/build.gradle.kts").isFile) {
                return dir
            }
            dir = dir.parentFile
        }
        error("Could not locate repository root containing gradle/libs.versions.toml")
    }

    private fun parseLibrariesFromToml(toml: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        var inLibraries = false
        val lineRegex = Regex("""^([A-Za-z0-9_-]+)\s*=\s*\{(.+)}\s*$""")
        val groupRegex = Regex("""group\s*=\s*"([^"]+)"""")
        val nameRegex = Regex("""name\s*=\s*"([^"]+)"""")
        val moduleRegex = Regex("""module\s*=\s*"([^"]+)"""")
        for (rawLine in toml.lines()) {
            val line = rawLine.trim()
            if (line.startsWith("[")) {
                inLibraries = (line == "[libraries]")
                continue
            }
            if (!inLibraries || line.isEmpty() || line.startsWith("#")) continue
            val match = lineRegex.matchEntire(line) ?: continue
            val key = match.groupValues[1]
            val body = match.groupValues[2]
            val module = moduleRegex.find(body)?.groupValues?.get(1)
            val coord = module ?: run {
                val g = groupRegex.find(body)?.groupValues?.get(1) ?: return@run null
                val n = nameRegex.find(body)?.groupValues?.get(1) ?: return@run null
                "$g:$n"
            }
            if (coord != null) {
                map[key] = coord
            }
        }
        return map
    }

    private fun parseImplementationAliases(gradle: String): Set<String> {
        val aliases = LinkedHashSet<String>()
        val regex = Regex("""^\s*implementation\(\s*(?:platform\()?\s*libs\.([A-Za-z0-9_.]+)\s*\)?\s*\)""")
        for (line in gradle.lines()) {
            val match = regex.find(line) ?: continue
            val dotted = match.groupValues[1]
            aliases.add(dotted.replace('.', '-'))
        }
        return aliases
    }
}
