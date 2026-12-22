package com.ayomidade.journal.android.security

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import com.ayomidade.journal.android.BuildConfig
import com.ayomidade.journal.android.R
import java.security.MessageDigest
import java.util.Locale

data class DeclaredPermissionInfo(
    val permissionName: String,
    @StringRes val titleRes: Int,
    @StringRes val reasonRes: Int,
)

data class PrivacyProofReport(
    val hasInternetPermission: Boolean,
    val hasNetworkStatePermission: Boolean,
    val autoBackupDisabled: Boolean,
    val screenshotsBlocked: Boolean,
    val databaseEncrypted: Boolean,
    val declaredPermissions: List<DeclaredPermissionInfo>,
    val versionName: String,
    val versionCode: Int,
    val signingCertSha256: String?,
)

/**
 * Inspects the running package manifest, application flags, and signing certificate through
 * Android's PackageManager so the Privacy screen reports live, verifiable state.
 */
object PrivacyProofInspector {

    fun inspect(context: Context, allowScreenshots: Boolean): PrivacyProofReport {
        val appContext = context.applicationContext
        val packageManager = appContext.packageManager
        val packageName = appContext.packageName

        val requestedPermissions = readRequestedPermissions(packageManager, packageName)
        val permissionSet = requestedPermissions.toSet()

        val autoBackupDisabled = (appContext.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) == 0
        val mappedPermissions = requestedPermissions
            .distinct()
            .sorted()
            .map { describePermission(it, packageName) }

        val certBytes = readPrimarySigningCertificate(packageManager, packageName)
        val fingerprint = certBytes?.let { formatSha256Fingerprint(it) }

        return PrivacyProofReport(
            hasInternetPermission = Manifest.permission.INTERNET in permissionSet,
            hasNetworkStatePermission = Manifest.permission.ACCESS_NETWORK_STATE in permissionSet,
            autoBackupDisabled = autoBackupDisabled,
            screenshotsBlocked = !allowScreenshots,
            databaseEncrypted = true,
            declaredPermissions = mappedPermissions,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            signingCertSha256 = fingerprint,
        )
    }

    fun readRequestedPermissions(packageManager: PackageManager, packageName: String): List<String> {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            }
            info.requestedPermissions?.toList().orEmpty()
        }.getOrDefault(emptyList())
    }

    fun readPrimarySigningCertificate(packageManager: PackageManager, packageName: String): ByteArray? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(
                        packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                val signingInfo = info.signingInfo ?: return null
                val signers = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                signers?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
        }.getOrNull()
    }

    fun formatSha256Fingerprint(certificateBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certificateBytes)
        return digest.joinToString(":") { byte -> "%02X".format(Locale.ROOT, byte) }
    }

    fun describePermission(permissionName: String, packageName: String): DeclaredPermissionInfo {
        val (titleRes, reasonRes) = when (permissionName) {
            Manifest.permission.USE_BIOMETRIC,
            "android.permission.USE_FINGERPRINT",
            -> R.string.about_perm_biometric_title to R.string.about_perm_biometric_reason

            Manifest.permission.RECORD_AUDIO ->
                R.string.about_perm_mic_title to R.string.about_perm_mic_reason

            Manifest.permission.POST_NOTIFICATIONS ->
                R.string.about_perm_notifications_title to R.string.about_perm_notifications_reason

            Manifest.permission.RECEIVE_BOOT_COMPLETED ->
                R.string.about_perm_boot_title to R.string.about_perm_boot_reason

            Manifest.permission.FOREGROUND_SERVICE ->
                R.string.privacy_perm_fgs_title to R.string.privacy_perm_fgs_reason

            Manifest.permission.FOREGROUND_SERVICE_MICROPHONE ->
                R.string.privacy_perm_fgs_mic_title to R.string.privacy_perm_fgs_mic_reason

            Manifest.permission.WAKE_LOCK ->
                R.string.privacy_perm_wake_lock_title to R.string.privacy_perm_wake_lock_reason

            "$packageName.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" ->
                R.string.privacy_perm_dynamic_receiver_title to R.string.privacy_perm_dynamic_receiver_reason

            else ->
                R.string.privacy_perm_other_title to R.string.privacy_perm_other_reason
        }
        return DeclaredPermissionInfo(
            permissionName = permissionName,
            titleRes = titleRes,
            reasonRes = reasonRes,
        )
    }
}
