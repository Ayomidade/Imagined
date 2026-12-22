package com.ayomidade.journal.android.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class PrivacyProofTest {

    @Test
    fun mergedManifests_allowOnlyRequiredOfflineAndMicServicePermissions() {
        val root = findRepoRoot()
        val debugManifest = File(
            root,
            "app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml",
        )
        assertTrue(
            "Merged debug manifest must exist at ${debugManifest.absolutePath}",
            debugManifest.isFile,
        )
        assertNoForbiddenPermissions(debugManifest)

        val releaseManifest = File(
            root,
            "app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml",
        )
        if (releaseManifest.isFile) {
            assertNoForbiddenPermissions(releaseManifest)
        }
    }

    @Test
    fun inspector_reportsLiveOfflineStateAndMapsAllDeclaredPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report = PrivacyProofInspector.inspect(context, allowScreenshots = false)

        assertFalse(report.hasInternetPermission)
        assertFalse(report.hasNetworkStatePermission)
        assertTrue(report.autoBackupDisabled)
        assertTrue(report.screenshotsBlocked)
        assertTrue(report.databaseEncrypted)
        assertTrue(report.versionName.isNotBlank())
        assertTrue(report.versionCode > 0)

        for (perm in report.declaredPermissions) {
            val title = context.getString(perm.titleRes)
            val reason = context.getString(perm.reasonRes)
            assertTrue("Missing title for ${perm.permissionName}", title.isNotBlank())
            assertTrue("Missing reason for ${perm.permissionName}", reason.isNotBlank())
            assertFalse(perm.permissionName == "android.permission.INTERNET")
            assertFalse(perm.permissionName == "android.permission.ACCESS_NETWORK_STATE")
            assertFalse(perm.permissionName == "android.permission.READ_PHONE_STATE")
        }
        val mappedNames = report.declaredPermissions.map { it.permissionName }.toSet()
        for (expected in setOf(
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MICROPHONE",
        )) {
            if (expected in mappedNames) {
                val entry = report.declaredPermissions.first { it.permissionName == expected }
                assertTrue(entry.titleRes != com.ayomidade.journal.android.R.string.privacy_perm_other_title)
            }
        }

        val allowedReport = PrivacyProofInspector.inspect(context, allowScreenshots = true)
        assertFalse(allowedReport.screenshotsBlocked)
    }

    @Test
    fun formatSha256Fingerprint_matchesKnownDigest() {
        val formatted = PrivacyProofInspector.formatSha256Fingerprint("abc".toByteArray(Charsets.UTF_8))
        val expected = "BA:78:16:BF:8F:01:CF:EA:41:41:40:DE:5D:AE:22:23:B0:03:61:A3:96:17:7A:9C:B4:10:FF:61:F2:00:15:AD"
        assertEquals(expected, formatted)
    }

    private fun assertNoForbiddenPermissions(manifestFile: File) {
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(manifestFile)

        val forbidden = setOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.READ_PHONE_STATE",
        )
        val allowedFgsPermissions = setOf(
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MICROPHONE",
        )
        val androidNs = "http://schemas.android.com/apk/res/android"
        val nodes = doc.getElementsByTagName("uses-permission")
        val found = mutableListOf<String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val name = el.attributes?.getNamedItemNS(androidNs, "name")?.nodeValue
                ?: el.attributes?.getNamedItem("android:name")?.nodeValue
                ?: continue
            found.add(name)
            assertFalse(
                "Forbidden permission $name found in ${manifestFile.path}",
                name in forbidden ||
                    (name.startsWith("android.permission.FOREGROUND_SERVICE_") && name !in allowedFgsPermissions),
            )
        }
        assertTrue(
            "FOREGROUND_SERVICE must be declared in ${manifestFile.path}",
            "android.permission.FOREGROUND_SERVICE" in found,
        )
        assertTrue(
            "FOREGROUND_SERVICE_MICROPHONE must be declared in ${manifestFile.path}",
            "android.permission.FOREGROUND_SERVICE_MICROPHONE" in found,
        )
        val sdk23Nodes = doc.getElementsByTagName("uses-permission-sdk-23")
        for (i in 0 until sdk23Nodes.length) {
            val el = sdk23Nodes.item(i)
            val name = el.attributes?.getNamedItemNS(androidNs, "name")?.nodeValue
                ?: el.attributes?.getNamedItem("android:name")?.nodeValue
                ?: continue
            assertFalse(
                "Forbidden permission $name found in ${manifestFile.path}",
                name in forbidden ||
                    (name.startsWith("android.permission.FOREGROUND_SERVICE_") && name !in allowedFgsPermissions),
            )
        }
        val services = doc.getElementsByTagName("service")
        var foundVoiceService = false
        for (i in 0 until services.length) {
            val el = services.item(i)
            val name = el.attributes?.getNamedItemNS(androidNs, "name")?.nodeValue
                ?: el.attributes?.getNamedItem("android:name")?.nodeValue
                ?: continue
            if (name.endsWith(".media.VoiceRecordingService")) {
                foundVoiceService = true
                val exported = el.attributes?.getNamedItemNS(androidNs, "exported")?.nodeValue
                    ?: el.attributes?.getNamedItem("android:exported")?.nodeValue
                val fgsType = el.attributes?.getNamedItemNS(androidNs, "foregroundServiceType")?.nodeValue
                    ?: el.attributes?.getNamedItem("android:foregroundServiceType")?.nodeValue
                assertEquals("VoiceRecordingService must not be exported", "false", exported)
                assertEquals("VoiceRecordingService must be microphone type", "microphone", fgsType)
            }
        }
        assertTrue("VoiceRecordingService must be declared in ${manifestFile.path}", foundVoiceService)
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
}
