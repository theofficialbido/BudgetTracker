package app.budgetsync

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.budgetsync.data.UpdateSource
import app.budgetsync.data.Updater

/** Shown over any screen when a newer version is found: what is new, and Update, Later or Skip this version. */
@Composable
fun UpdatePrompt(vm: MainViewModel) {
    val ctx = LocalContext.current
    val info by vm.updatePrompt.collectAsState()
    val installing by vm.installingUpdate.collectAsState()
    val progress by vm.updateProgress.collectAsState()
    val error by vm.updateError.collectAsState()
    val u = info ?: return
    AlertDialog(
        onDismissRequest = { if (!installing) vm.dismissUpdatePrompt() },
        title = { Text("Version ${u.versionName} is available") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        u.notes.ifBlank { if (u.source == UpdateSource.BASECAMP) "Published on your BaseCamp." else "See the release page for what is new." },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    "Your entries, budgets and settings are kept.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (installing) {
                    val p = progress
                    if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !installing,
                onClick = {
                    if (Updater.canInstall(ctx)) vm.installUpdate()
                    else { vm.explainInstallPermission(); Updater.openInstallPermissionSettings(ctx) }
                },
            ) { Text(if (installing) "Downloading…" else "Update") }
        },
        dismissButton = {
            Column {
                TextButton(enabled = !installing, onClick = { vm.dismissUpdatePrompt() }) { Text("Later") }
                TextButton(enabled = !installing, onClick = { vm.skipUpdate(u.versionName) }) { Text("Skip this version") }
            }
        },
    )
}
