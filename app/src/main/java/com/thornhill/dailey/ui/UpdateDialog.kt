package com.thornhill.dailey.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.thornhill.dailey.BuildConfig
import com.thornhill.dailey.sync.UpdateInfo
import java.io.File
import java.util.Locale

private fun fmtMb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))

@Composable
fun UpdateDialog(
    info: UpdateInfo,
    downloading: Boolean,
    downloadedBytes: Long,
    totalBytes: Long,
    downloadedFile: File?,
    needsPermission: Boolean,
    errorMsg: String?,
    onDownloadClick: () -> Unit,
    onInstallClick: () -> Unit,
    onPermissionClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val isReady = downloadedFile != null && downloadedFile.exists()

    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        title = {
            Text("Update Available · v${info.versionName}", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Current: v${BuildConfig.VERSION_NAME} → New: v${info.versionName}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                if (info.notes.isNotBlank()) {
                    Text(info.notes, style = MaterialTheme.typography.bodySmall)
                }
                if (downloading) {
                    if (totalBytes > 0L) {
                        val frac = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        val pct = (frac * 100).toInt()
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Text("${fmtMb(downloadedBytes)} / ${fmtMb(totalBytes)} ($pct%)", style = MaterialTheme.typography.labelSmall)
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Downloaded ${fmtMb(downloadedBytes)}...", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (isReady && needsPermission) {
                    Text(
                        text = "Allow \"Install unknown apps\" for Dailey in Settings, then come back and tap Install Now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when {
                downloading -> TextButton(onClick = {}, enabled = false) { Text("Downloading...") }
                isReady && needsPermission -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onPermissionClick) { Text("Settings") }
                    Button(onClick = onInstallClick) { Text("Install Now") }
                }
                isReady -> Button(onClick = onInstallClick) { Text("Install Now") }
                else -> Button(onClick = onDownloadClick) {
                    Text(if (errorMsg != null) "Retry" else "Download & Install")
                }
            }
        },
        dismissButton = {
            if (!downloading) {
                TextButton(onClick = onDismiss) { Text("Later") }
            }
        }
    )
}
