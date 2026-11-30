package com.bido.budgetsync.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bido.budgetsync.MainViewModel
import com.bido.budgetsync.data.Accounts
import com.bido.budgetsync.data.AlertRules
import com.bido.budgetsync.data.Alerts
import com.bido.budgetsync.data.TrainingExport
import com.bido.budgetsync.data.UpdateCheck
import com.bido.budgetsync.data.Updater
import com.bido.budgetsync.notify.TeldaNotifications
import com.bido.budgetsync.sms.SmsInboxScanner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val savedHost by vm.host.collectAsState()
    val savedToken by vm.token.collectAsState()
    // Re-read the "install unknown apps" permission when coming back from Android's settings screen.
    var canInstall by remember { mutableStateOf(Updater.canInstall(ctx)) }
    // Same for Notification access, which is given on Android's own settings page.
    var notificationAccess by remember { mutableStateOf(TeldaNotifications.hasAccess(ctx)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canInstall = Updater.canInstall(ctx)
                val had = notificationAccess
                notificationAccess = TeldaNotifications.hasAccess(ctx)
                if (notificationAccess && !had) TeldaNotifications.rebind(ctx)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val alertsCategory by vm.alertsCategory.collectAsState()
    val alertsReminder by vm.alertsReminder.collectAsState()
    val reminderHour by vm.reminderHour.collectAsState()
    var pendingAlert by remember { mutableStateOf<String?>(null) }
    fun applyAlert(which: String, on: Boolean) {
        if (which == "category") vm.setAlerts(category = on) else vm.setAlerts(reminder = on)
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingAlert?.let { applyAlert(it, true) }
        pendingAlert = null
    }
    fun toggleAlert(which: String, on: Boolean) {
        when {
            !on || Alerts.hasPermission(ctx) -> applyAlert(which, on)
            else -> { pendingAlert = which; notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
    val update by vm.update.collectAsState()
    val checking by vm.checkingUpdate.collectAsState()
    val autoDiscover by vm.autoDiscover.collectAsState()
    val syncEnabled by vm.syncEnabled.collectAsState()
    val syncStatus by vm.syncStatus.collectAsState()
    val senderAccounts by vm.senderAccounts.collectAsState()
    val smsEnabled by vm.smsEnabled.collectAsState()
    val smsIncome by vm.smsIncome.collectAsState()
    val teldaEnabled by vm.teldaEnabled.collectAsState()
    val trainingLog by vm.trainingLog.collectAsState()
    val trainingCount by vm.trainingCount.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    val senders by vm.senders.collectAsState()
    val found by vm.foundSenders.collectAsState()
    var host by remember(savedHost) { mutableStateOf(savedHost) }
    var token by remember(savedToken) { mutableStateOf(savedToken) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.READ_SMS] == true) vm.setSmsEnabled(true) else vm.setSmsEnabled(false)
    }
    LaunchedEffect(smsEnabled) { if (smsEnabled) vm.refreshSenders() }

    val installed = remember { Updater.installedVersion(ctx) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(
            Modifier
                .padding(bottom = pad.calculateBottomPadding())
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            GradientHeader(title = "Settings", subtitle = "Budget ${installed.second}", onBack = onBack)

            Column(
                Modifier.padding(start = Spacing.screen, end = Spacing.screen, top = Spacing.xs, bottom = Spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                // ---- Accounts ------------------------------------------------------------------------------------
                SectionHeader("Accounts")
                AppCard { AccountsCard(vm) }

                // ---- Bank SMS and Telda --------------------------------------------------------------------------
                SectionHeader("Bank SMS and Telda")
                AppCard {
                    Column {
                        SwitchRow(
                            Icons.Rounded.Sms, "Detect bank SMS", "Read on this phone only. Amounts wait in To review.", smsEnabled,
                            infoTitle = "Bank SMS",
                            info = "Off by default. Messages from the senders you tick are read on this phone only; nothing from them is sent " +
                                "anywhere. Detected amounts wait in To review until you confirm them.",
                        ) { on ->
                            if (!on) vm.setSmsEnabled(false)
                            else if (SmsInboxScanner.hasPermission(ctx)) vm.setSmsEnabled(true)
                            else permission.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                        }
                        if (smsEnabled) {
                            RowDivider()
                            Column(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Tick your bank's sender", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                    TextButton(onClick = { vm.refreshSenders() }) {
                                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(Spacing.xs))
                                        Text("Refresh")
                                    }
                                }
                                val shown = (found + senders.filter { s -> found.none { SmsInboxScanner.sameSender(it, s) } }).take(60)
                                if (shown.isEmpty()) {
                                    Text(
                                        "No senders found in the inbox yet.", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                shown.forEach { s ->
                                    val on = senders.any { SmsInboxScanner.sameSender(it, s) }
                                    Row(
                                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Checkbox) { vm.toggleSender(s, it) },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(end = Spacing.md))
                                        Text(s, style = MaterialTheme.typography.bodyLarge)
                                    }
                                    if (on) {
                                        // which account this sender's messages are about; QNB and HSBC senders are guessed
                                        val current = senderAccounts.let { vm.senderAccount(s) }
                                        Column(Modifier.padding(start = Spacing.xxl + Spacing.xs, bottom = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                                            Text(
                                                if (current == null) "Which account? Not set yet" else "Account",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (current == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            AccountChips(current, { vm.setSenderAccount(s, it) })
                                        }
                                    }
                                }
                            }
                        }
                        RowDivider()
                        SwitchRow(
                            Icons.Rounded.NotificationsActive, "Read Telda notifications", "Payments and money received wait in To review.", teldaEnabled,
                            infoTitle = "Telda notifications",
                            info = "Off by default. Payments and money received in Telda wait in To review like bank SMS. Only Telda's " +
                                "notifications are read, on this phone only. Needs Notification access in Android's settings. If Android says " +
                                "the setting is restricted, open App info for Budget Tracker, tap the three dots and choose Allow restricted settings.",
                        ) { on ->
                            vm.setTeldaEnabled(on)
                            if (on && !notificationAccess) TeldaNotifications.openAccessSettings(ctx)
                        }
                        if (teldaEnabled && !notificationAccess) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = Spacing.md, end = Spacing.sm, bottom = Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
                                Text(
                                    "Notification access is off, so Telda can't be read yet.",
                                    Modifier.weight(1f).padding(horizontal = Spacing.sm),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                )
                                TextButton(onClick = { TeldaNotifications.openAccessSettings(ctx) }) { Text("Allow") }
                            }
                        }
                        if (smsEnabled || teldaEnabled) {
                            RowDivider()
                            SwitchRow(
                                categoryIconIncome(), "Detect incoming money", "IPN transfers, salary and deposits wait as income.", smsIncome,
                                infoTitle = "Incoming money",
                                info = "IPN (InstaPay) transfers, salary, deposits and money received in Telda wait in To review as income, " +
                                    "never as an expense.",
                            ) { vm.setSmsIncome(it) }
                        }
                    }
                }

                // ---- Alerts and reminders ------------------------------------------------------------------------
                SectionHeader("Alerts and reminders")
                AppCard {
                    Column {
                        SwitchRow(
                            Icons.Rounded.Notifications, "Category alerts", "When a category reaches WATCH or OVER.", alertsCategory,
                        ) { toggleAlert("category", it) }
                        RowDivider()
                        SwitchRow(
                            Icons.Rounded.Alarm, "Evening reminder at ${hourLabel(reminderHour)}",
                            "Log the day's expenses. Tapping it opens Add expense.", alertsReminder,
                        ) { toggleAlert("reminder", it) }
                        if (alertsReminder) {
                            Column(
                                Modifier.padding(horizontal = Spacing.md).padding(bottom = Spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                FieldLabel("Time")
                                ChipScroller {
                                    AlertRules.REMINDER_HOURS.forEach { h ->
                                        FilterChip(
                                            selected = reminderHour == h, onClick = { vm.setReminderHour(h) }, label = { Text(hourLabel(h)) },
                                            shape = RoundedCornerShape(Corners.chip),
                                        )
                                    }
                                }
                                TextButton(onClick = {
                                    if (Alerts.hasPermission(ctx)) vm.sendTestReminder()
                                    else notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }) { Text("Send a test notification") }
                            }
                        }
                    }
                }

                // ---- BaseCamp ------------------------------------------------------------------------------------
                SectionHeader("BaseCamp")
                AppCard {
                    Column {
                        SwitchRow(
                            Icons.Rounded.CloudSync, "Send my budget to BaseCamp", "A read-only copy for Claude on the laptop.", syncEnabled,
                            infoTitle = "BaseCamp",
                            info = "BaseCamp, on the laptop, delivers app updates and keeps a read-only copy of your budget so Claude can " +
                                "answer questions about it. A copy goes out a few seconds after each change, when the app opens and every " +
                                "hour, whenever BaseCamp is reachable. This phone stays the only place your data is changed.",
                        ) { vm.setSyncEnabled(it) }
                        if (syncEnabled) {
                            val failed = syncStatus.startsWith("Couldn't")
                            Row(
                                Modifier.fillMaxWidth().padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (failed) {
                                    Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(Spacing.sm))
                                }
                                Text(
                                    syncStatus, style = MaterialTheme.typography.bodySmall,
                                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        RowDivider()
                        SwitchRow(
                            Icons.Rounded.Wifi, "Find BaseCamp automatically", "Looks for it on whatever Wi-Fi you're on.", autoDiscover,
                        ) { vm.setAutoDiscover(it) }
                        Column(
                            Modifier.padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            OutlinedTextField(
                                value = host, onValueChange = { host = it },
                                label = { Text(if (autoDiscover) "Backup address (name or IP, with port)" else "Address (name or IP, with port)") },
                                singleLine = true, shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = token, onValueChange = { token = it }, label = { Text("BaseCamp code (same as in the ToDo app)") },
                                singleLine = true, shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = { vm.saveConnection(host, token) }, enabled = !checking,
                                shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) { Text("Save and test connection") }
                        }
                    }
                }

                AppCard {
                    Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        SettingRow(
                            Icons.Rounded.SystemUpdate, "App updates", "Installed: ${installed.second} (build ${installed.first})",
                            padding = false,
                        ) {
                            InfoButton("App updates", "Updates come from BaseCamp and install over this app, so your entries, plans, categories and settings are kept.")
                        }
                        when (val u = update) {
                            is UpdateCheck.Available -> Pill("Update available: ${u.info.versionName} (build ${u.info.versionCode})", MaterialTheme.colorScheme.primary)
                            is UpdateCheck.UpToDate -> Pill("You have the latest version", incomeColor())
                            is UpdateCheck.Failed -> Text(u.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            null -> {}
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            OutlinedButton(onClick = { vm.checkForUpdate() }, enabled = !checking) { Text(if (checking) "Working…" else "Check for update") }
                            if (update is UpdateCheck.Available) {
                                Button(
                                    onClick = { if (canInstall) vm.installUpdate() else Updater.openInstallPermissionSettings(ctx) },
                                    enabled = !checking,
                                ) { Text(if (canInstall) "Download and install" else "Allow installs, then tap again") }
                            }
                        }
                    }
                }

                // ---- Training log --------------------------------------------------------------------------------
                SectionHeader("Training log")
                AppCard {
                    Column {
                        SwitchRow(
                            Icons.Rounded.Description, "Keep a training log", "$trainingCount message${if (trainingCount == 1) "" else "s"} kept on this phone.", trainingLog,
                            infoTitle = "Training log",
                            info = "Keeps the text of every bank SMS from your ticked senders and every Telda notification the app reads, " +
                                "what it made of each, and what you did in To review, so the rules can be refined. It stays on this " +
                                "phone until you export it. One-time codes are masked; the BaseCamp code is never included.",
                        ) { vm.setTrainingLog(it) }
                        FlowRow(
                            Modifier.padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.md),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Button(onClick = { vm.exportTraining { file -> TrainingExport.share(ctx, file) } }) { Text("Export") }
                            OutlinedButton(onClick = { confirmClear = true }, enabled = trainingCount > 0) { Text("Clear") }
                        }
                    }
                }
                if (confirmClear) {
                    AlertDialog(
                        onDismissRequest = { confirmClear = false },
                        title = { Text("Clear the training log?") },
                        text = { Text("All $trainingCount kept messages are deleted from this phone. Export first if you still need them.") },
                        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearTraining() }) { Text("Clear") } },
                        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
                    )
                }
            }
        }
    }
}

/** 21 -> "9pm", 12 -> "12pm", 0 -> "12am". */
fun hourLabel(hour: Int): String = "${if (hour % 12 == 0) 12 else hour % 12}${if (hour < 12) "am" else "pm"}"

private fun categoryIconIncome(): ImageVector = categoryIcon(MainViewModel.INCOME)

// ---- accounts ---------------------------------------------------------------------------------------------------

/** Each account's opening balance and day (tap Change) and its icon and colour (tap the badge or the palette button). */
@Composable
private fun AccountsCard(vm: MainViewModel) {
    val settings by vm.accountSettings.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    var editingLook by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(vertical = Spacing.xs)) {
        Row(Modifier.padding(start = Spacing.md, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${Accounts.HUB} funds the others. Set each opening balance and day.",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            InfoButton(
                "Account balances",
                "${Accounts.HUB} is the main account that funds the others. Each balance is its opening balance plus every entry " +
                    "from its opening day on. Entries saved before accounts existed are not counted. Tap an icon to change its look.",
            )
        }
        settings.forEachIndexed { i, s ->
            if (i > 0) RowDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Spacing.md, vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                AccountBadge(
                    s.name, size = 40.dp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClickLabel = "Change ${s.name} icon and colour", role = Role.Button) { editingLook = s.name },
                )
                Column(Modifier.weight(1f).padding(horizontal = Spacing.md)) {
                    Text(s.name, style = MaterialTheme.typography.bodyLarge)
                    val day = runCatching { LocalDate.parse(s.openingDay) }.getOrNull()
                    Text(
                        "${moneyPrecise(s.openingBalance)} EGP from ${day?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) ?: s.openingDay}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { editingLook = s.name }) {
                    Icon(Icons.Rounded.Palette, "Change ${s.name} icon and colour", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { editing = s.name }) { Text("Change") }
            }
        }
    }
    editingLook?.let { name ->
        AccountLookSheet(name, balance = null, onSave = { vm.setAccountLook(name, it) }, onDismiss = { editingLook = null })
    }
    editing?.let { name ->
        val s = settings.first { it.name == name }
        OpeningDialog(
            name, s.openingBalance, runCatching { LocalDate.parse(s.openingDay) }.getOrDefault(LocalDate.now()),
            onSave = { amount, day -> vm.setOpening(name, amount, day) }, onDismiss = { editing = null },
        )
    }
}


// ---- rows -------------------------------------------------------------------------------------------------------

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(horizontal = Spacing.md), color = MaterialTheme.colorScheme.outlineVariant)
}

/** One setting: a tonal icon on the left, a title and one line under it, and a control on the right. */
@Composable
private fun SettingRow(
    icon: ImageVector, title: String, description: String?, modifier: Modifier = Modifier, padding: Boolean = true,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp).then(if (padding) Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TonalIcon(icon, MaterialTheme.colorScheme.primary, size = 40.dp, iconSize = 22.dp)
        Column(Modifier.weight(1f).padding(horizontal = Spacing.md)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing()
    }
}

/** A setting with a switch on the right and, where the detail is really needed, a "?" that explains it. */
@Composable
private fun SwitchRow(
    icon: ImageVector, title: String, description: String?, checked: Boolean,
    infoTitle: String? = null, info: String? = null, onChange: (Boolean) -> Unit,
) {
    SettingRow(icon, title, description) {
        if (infoTitle != null && info != null) InfoButton(infoTitle, info)
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = title })
    }
}

/** A small "?" button that opens a dialog with the longer explanation. */
@Composable
private fun InfoButton(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(Icons.Rounded.Info, contentDescription = "About $title", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Got it") } },
        )
    }
}
