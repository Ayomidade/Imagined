package com.ayomidade.journal.android.ui.privacy

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.security.DeclaredPermissionInfo
import com.ayomidade.journal.android.security.PrivacyProofInspector
import com.ayomidade.journal.android.ui.settings.SettingsDivider
import com.ayomidade.journal.android.ui.settings.SettingsSection
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyProofScreen(
    allowScreenshots: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val report = remember(context, allowScreenshots) {
        PrivacyProofInspector.inspect(context, allowScreenshots)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.privacy_proof_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("privacy_proof_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("privacy_proof_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "privacy_hero") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("privacy_proof_hero"),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = stringResource(R.string.privacy_proof_offline_statement),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.privacy_proof_cloud_explanation),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.privacy_proof_honest_limits),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }

                item(key = "privacy_checks") {
                    SettingsSection(title = stringResource(R.string.privacy_proof_checks_heading)) {
                        PrivacyCheckRow(
                            passed = !report.hasInternetPermission,
                            title = stringResource(R.string.privacy_proof_check_internet_title),
                            detail = stringResource(
                                if (!report.hasInternetPermission) {
                                    R.string.privacy_proof_check_internet_yes
                                } else {
                                    R.string.privacy_proof_check_internet_no
                                },
                            ),
                            testTag = "privacy_check_internet",
                        )
                        SettingsDivider()
                        PrivacyCheckRow(
                            passed = !report.hasNetworkStatePermission,
                            title = stringResource(R.string.privacy_proof_check_network_title),
                            detail = stringResource(
                                if (!report.hasNetworkStatePermission) {
                                    R.string.privacy_proof_check_network_yes
                                } else {
                                    R.string.privacy_proof_check_network_no
                                },
                            ),
                            testTag = "privacy_check_network",
                        )
                        SettingsDivider()
                        PrivacyCheckRow(
                            passed = report.autoBackupDisabled,
                            title = stringResource(R.string.privacy_proof_check_autobackup_title),
                            detail = stringResource(
                                if (report.autoBackupDisabled) {
                                    R.string.privacy_proof_check_autobackup_yes
                                } else {
                                    R.string.privacy_proof_check_autobackup_no
                                },
                            ),
                            testTag = "privacy_check_autobackup",
                        )
                        SettingsDivider()
                        PrivacyCheckRow(
                            passed = report.screenshotsBlocked,
                            title = stringResource(R.string.privacy_proof_check_screenshots_title),
                            detail = stringResource(
                                if (report.screenshotsBlocked) {
                                    R.string.privacy_proof_check_screenshots_yes
                                } else {
                                    R.string.privacy_proof_check_screenshots_no
                                },
                            ),
                            testTag = "privacy_check_screenshots",
                        )
                        SettingsDivider()
                        PrivacyCheckRow(
                            passed = report.databaseEncrypted,
                            title = stringResource(R.string.privacy_proof_check_db_title),
                            detail = stringResource(R.string.privacy_proof_check_db_yes),
                            testTag = "privacy_check_database",
                        )
                    }
                }

                item(key = "privacy_permissions") {
                    SettingsSection(title = stringResource(R.string.privacy_proof_permissions_heading)) {
                        if (report.declaredPermissions.isEmpty()) {
                            Text(
                                text = stringResource(R.string.privacy_proof_permissions_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        } else {
                            report.declaredPermissions.forEachIndexed { index, info ->
                                if (index > 0) SettingsDivider()
                                DeclaredPermissionRow(info = info)
                            }
                        }
                    }
                }

                item(key = "privacy_identity") {
                    val copiedText = stringResource(R.string.privacy_proof_signature_copied)
                    val sigLabel = stringResource(R.string.privacy_proof_signature_label)
                    SettingsSection(title = stringResource(R.string.privacy_proof_build_heading)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.privacy_proof_version_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(
                                    R.string.privacy_proof_version_value,
                                    report.versionName,
                                    report.versionCode,
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("privacy_proof_version"),
                            )
                        }
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = sigLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = report.signingCertSha256
                                    ?: stringResource(R.string.privacy_proof_signature_unavailable),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("privacy_proof_signature"),
                            )
                            if (report.signingCertSha256 != null) {
                                OutlinedButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                                        clipboard?.setPrimaryClip(
                                            ClipData.newPlainText(sigLabel, report.signingCertSha256),
                                        )
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                copiedText,
                                                duration = SnackbarDuration.Short,
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("privacy_proof_copy_signature_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.privacy_proof_copy_signature))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyCheckRow(
    passed: Boolean,
    title: String,
    detail: String,
    testTag: String,
) {
    val statusLabel = stringResource(
        if (passed) R.string.privacy_proof_check_pass else R.string.privacy_proof_check_warn,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $statusLabel. $detail"
            }
            .testTag(testTag),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = if (passed) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
            contentDescription = null,
            tint = if (passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 2.dp).size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeclaredPermissionRow(info: DeclaredPermissionInfo) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = stringResource(info.titleRes),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = info.permissionName,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(info.reasonRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
