package app.budgetsync.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarViewDay
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.budgetsync.MainViewModel
import app.budgetsync.data.AccountSetting
import app.budgetsync.data.Accounts
import app.budgetsync.data.CategoryOrder
import app.budgetsync.data.AlertRules
import app.budgetsync.data.BackupException
import app.budgetsync.data.BackupImport
import app.budgetsync.data.Alerts
import app.budgetsync.data.ThemeChoice
import app.budgetsync.data.ThemeMode
import app.budgetsync.data.ThemeSpec
import app.budgetsync.data.Themes
import app.budgetsync.data.TrainingExport
import app.budgetsync.data.UpdateCheck
import app.budgetsync.data.UpdateSource
import app.budgetsync.data.Updater
import app.budgetsync.notify.TeldaNotifications
import app.budgetsync.sms.SmsInboxScanner
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Which bottom sheet or dialog of Settings is open. */
private enum class SettingsSheet { CUSTOM_THEME, SENDERS, CARDS, REMINDER_TIME, CONNECTION, TRAINING }

/**
 * Settings, as short grouped lists: Appearance, Accounts, Categories, Bank SMS and Telda, Reminders and alerts, Sync and
 * updates, Data and privacy, About. Each row has an icon, a title and its current value under it; rows with a chevron
 * open a sheet or dialog with the rarely used detail (senders, cards, connection, message log, reminder time, custom colours).
 */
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
    var smsAccess by remember { mutableStateOf(SmsInboxScanner.hasPermission(ctx)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canInstall = Updater.canInstall(ctx)
                val had = notificationAccess
                notificationAccess = TeldaNotifications.hasAccess(ctx)
                smsAccess = SmsInboxScanner.hasPermission(ctx)
                if (notificationAccess && !had) TeldaNotifications.rebind(ctx)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val alertsCategory by vm.alertsCategory.collectAsState()
    val alertsReminder by vm.alertsReminder.collectAsState()
    val reminderHour by vm.reminderHour.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    /** Android may refuse a permission without asking again, so say so and offer its settings page. */
    fun sayBlocked(text: String, settings: Intent) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(text, actionLabel = "Open settings", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                runCatching { ctx.startActivity(settings) }
            }
        }
    }
    fun sayNotificationsBlocked() = sayBlocked(
        "Notifications are off for BudgetSync.",
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
    )
    var pendingAlert by remember { mutableStateOf<String?>(null) }   // "category", "reminder" or "test"
    fun applyAlert(which: String, on: Boolean) {
        if (which == "category") vm.setAlerts(category = on) else vm.setAlerts(reminder = on)
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val which = pendingAlert
        pendingAlert = null
        when {
            !granted -> sayNotificationsBlocked()
            which == "test" -> vm.sendTestReminder()
            which != null -> applyAlert(which, true)
        }
    }
    fun toggleAlert(which: String, on: Boolean) {
        when {
            !on || Alerts.hasPermission(ctx) -> {
                applyAlert(which, on)
                if (on && !Alerts.canNotify(ctx)) sayNotificationsBlocked()
            }
            else -> { pendingAlert = which; notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
    val update by vm.update.collectAsState()
    val checking by vm.checkingUpdate.collectAsState()
    val installing by vm.installingUpdate.collectAsState()
    val updateProgress by vm.updateProgress.collectAsState()
    val updateError by vm.updateError.collectAsState()
    val updateAuto by vm.updateAuto.collectAsState()
    val updateSource by vm.updateSource.collectAsState()
    val updateChecked by vm.updateCheckedMs.collectAsState()
    val sampleLoaded by vm.sampleLoaded.collectAsState()
    val connectionTest by vm.connectionTest.collectAsState()
    val testingConnection by vm.testingConnection.collectAsState()
    val autoDiscover by vm.autoDiscover.collectAsState()
    val syncEnabled by vm.syncEnabled.collectAsState()
    val syncStatus by vm.syncStatus.collectAsState()
    val senderAccounts by vm.senderAccounts.collectAsState()
    val smsEnabled by vm.smsEnabled.collectAsState()
    val smsIncome by vm.smsIncome.collectAsState()
    val teldaEnabled by vm.teldaEnabled.collectAsState()
    val trainingLog by vm.trainingLog.collectAsState()
    val dayTotals by vm.dayTotals.collectAsState()
    val trainingCount by vm.trainingCount.collectAsState()
    val senders by vm.senders.collectAsState()
    val categories by vm.categories.collectAsState()
    val cardAccounts by vm.cardAccounts.collectAsState()
    val theme by vm.theme.collectAsState()
    var sheet by remember { mutableStateOf<SettingsSheet?>(null) }
    var confirmSample by remember { mutableStateOf(false) }
    var importPreview by remember { mutableStateOf<BackupImport.Preview?>(null) }
    var importing by remember { mutableStateOf(false) }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importing = true
            try {
                importPreview = BackupImport.inspect(ctx, uri)
            } catch (e: BackupException) {
                snackbar.showSnackbar(e.message ?: "Could not read this backup file.")
            } finally {
                importing = false
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        smsAccess = SmsInboxScanner.hasPermission(ctx)
        if (result[Manifest.permission.READ_SMS] == true) vm.setSmsEnabled(true)
        else {
            vm.setSmsEnabled(false)
            sayBlocked(
                "BudgetSync isn't allowed to read SMS.",
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)),
            )
        }
    }
    LaunchedEffect(smsEnabled) { if (smsEnabled) vm.refreshSenders() }

    val installed = remember { Updater.installedVersion(ctx) }
    val updateSummary = when (val u = update) {
        is UpdateCheck.Available -> "Version ${u.info.versionName} is available"
        is UpdateCheck.UpToDate -> "You're up to date"
        is UpdateCheck.Failed -> null
        null -> "Installed: ${installed.second} · build ${installed.first}"
    }?.let { s -> if (updateChecked > 0 && update !is UpdateCheck.Failed) s + "\nLast checked " + lastChecked(updateChecked) else s }
    val themeSummary = themeSummary(theme)

    Scaffold(containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        Column(
            Modifier
                .padding(bottom = pad.calculateBottomPadding())
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            GradientHeader(title = "Settings", subtitle = "$themeSummary · BudgetSync ${installed.second}", onBack = onBack)

            Column(
                Modifier.padding(start = Spacing.screen, end = Spacing.screen, top = Spacing.xs, bottom = Spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                // ---- Appearance ----------------------------------------------------------------------------------
                SectionHeader("Appearance")
                AppCard { AppearanceCard(vm, theme, onCustom = { sheet = SettingsSheet.CUSTOM_THEME }) }
                AppCard {
                    SwitchRow(
                        Icons.Rounded.CalendarViewDay, "Show each day's total",
                        if (dayTotals) "Next to each day: green when more came in, red when more went out" else "Off",
                        dayTotals,
                        infoTitle = "Each day's total",
                        info = "Next to each day on Home and in a category: the money that came in that day minus what you spent. " +
                            "Transfers between your accounts, debts and other people's shares don't count. On Home it follows the filter you picked.",
                        onChange = vm::setDayTotals,
                    )
                }

                // ---- Accounts ------------------------------------------------------------------------------------
                SectionHeader("Accounts")
                AppCard { AccountsCard(vm, categories) }

                // ---- Categories ----------------------------------------------------------------------------------
                SectionHeader("Categories")
                AppCard {
                    NavRow(
                        Icons.Rounded.Category, "Categories and plans",
                        "Add, rename and reorder them on Home. Open a category to set its monthly plan.",
                        onClickLabel = "Go to Home", onClick = onBack,
                    )
                }

                // ---- Bank SMS and Telda --------------------------------------------------------------------------
                SectionHeader("Bank SMS and Telda")
                AppCard {
                    Column {
                        SwitchRow(
                            Icons.Rounded.Sms, "Detect bank SMS", if (smsEnabled) "On · read on this phone only" else "Off", smsEnabled,
                            infoTitle = "Bank SMS",
                            info = "Off by default. Messages from the senders you tick are read on this phone only; nothing from them is sent " +
                                "anywhere. Detected amounts wait in To review until you confirm them.",
                        ) { on ->
                            if (!on) vm.setSmsEnabled(false)
                            else if (SmsInboxScanner.hasPermission(ctx)) vm.setSmsEnabled(true)
                            else permission.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                        }
                        if (smsEnabled && !smsAccess) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = Spacing.md, end = Spacing.sm, bottom = Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
                                Text(
                                    "SMS access is off, so bank messages can't be read yet.",
                                    Modifier.weight(1f).padding(horizontal = Spacing.sm),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                )
                                TextButton(onClick = {
                                    permission.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                                }) { Text("Allow") }
                            }
                        }
                        if (smsEnabled) {
                            RowDivider()
                            val ticked = senders.sorted()
                            val missing = senderAccounts.let { ticked.count { vm.senderAccount(it) == null } }
                            NavRow(
                                Icons.Rounded.Forum, "Senders and accounts",
                                if (ticked.isEmpty()) "None ticked yet. Tick your bank's sender."
                                else ticked.joinToString(", ") { s -> "$s → ${vm.senderAccount(s) ?: "?"}" },
                                warning = if (missing > 0) "$missing need${if (missing == 1) "s" else ""} an account" else null,
                                onClick = { sheet = SettingsSheet.SENDERS },
                            )
                            RowDivider()
                            NavRow(
                                Icons.Rounded.CreditCard, "Cards and account numbers",
                                if (cardAccounts.isEmpty()) "Linked when you confirm a message that names one"
                                else cardAccounts.entries.sortedBy { it.key }.joinToString(", ") { (ref, a) -> "••$ref → $a" },
                                onClick = { sheet = SettingsSheet.CARDS },
                            )
                        }
                        RowDivider()
                        SwitchRow(
                            Icons.Rounded.NotificationsActive, "Read Telda notifications",
                            if (teldaEnabled) "On · payments and money received wait in To review" else "Off", teldaEnabled,
                            infoTitle = "Telda notifications",
                            info = "Off by default. Payments and money received in Telda wait in To review like bank SMS. Only Telda's " +
                                "notifications are read, on this phone only. Needs Notification access in Android's settings. If Android says " +
                                "the setting is restricted, open App info for BudgetSync, tap the three dots and choose Allow restricted settings.",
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
                        if (teldaEnabled) {
                            val teldaAccount = senderAccounts.let { vm.senderAccount(TeldaNotifications.SENDER) }
                            Column(
                                Modifier.padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
                            ) {
                                Text(
                                    if (teldaAccount == null) "Which account is Telda? Not set yet" else "Telda account",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (teldaAccount == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                AccountChips(teldaAccount, { vm.setSenderAccount(TeldaNotifications.SENDER, it) })
                            }
                        }
                        if (smsEnabled || teldaEnabled) {
                            RowDivider()
                            SwitchRow(
                                categoryIconIncome(), "Detect incoming money",
                                if (smsIncome) "IPN transfers, salary and deposits wait as income" else "Off", smsIncome,
                                infoTitle = "Incoming money",
                                info = "IPN (InstaPay) transfers, salary, deposits and money received in Telda wait in To review as income, " +
                                    "never as an expense.",
                            ) { vm.setSmsIncome(it) }
                        }
                    }
                }

                // ---- Reminders and alerts ------------------------------------------------------------------------
                SectionHeader("Reminders and alerts")
                AppCard {
                    Column {
                        SwitchRow(
                            Icons.Rounded.Notifications, "Category alerts",
                            if (alertsCategory) "When a category reaches WATCH or OVER" else "Off", alertsCategory,
                        ) { toggleAlert("category", it) }
                        RowDivider()
                        SwitchRow(
                            Icons.Rounded.Alarm, "Evening reminder",
                            if (alertsReminder) "Every day at ${hourLabel(reminderHour)}. Tapping it opens Add expense." else "Off", alertsReminder,
                        ) { toggleAlert("reminder", it) }
                        if (alertsReminder) {
                            RowDivider()
                            NavRow(Icons.Rounded.Schedule, "Reminder time", hourLabel(reminderHour), onClick = { sheet = SettingsSheet.REMINDER_TIME })
                            RowDivider()
                            NavRow(
                                Icons.Rounded.NotificationsActive, "Send a test notification", "Shows the reminder now",
                                chevron = false,
                                onClick = {
                                    when {
                                        !Alerts.hasPermission(ctx) -> {
                                            pendingAlert = "test"
                                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        Alerts.canNotify(ctx) -> vm.sendTestReminder()
                                        else -> sayNotificationsBlocked()
                                    }
                                },
                            )
                        }
                    }
                }

                // ---- Sync and updates ----------------------------------------------------------------------------
                SectionHeader("BaseCamp sync")
                AppCard {
                    Column {
                        SwitchRow(
                            Icons.Rounded.CloudSync, "Send a copy to BaseCamp",
                            if (syncEnabled) "A read-only copy on your computer" else "Off", syncEnabled,
                            infoTitle = "BaseCamp",
                            info = "Optional. BaseCamp, the companion app for Windows, delivers app updates and keeps a read-only copy of " +
                                "your budget on your computer, where its tools and assistants can read it. A copy goes out a few seconds " +
                                "after each change, when the app opens and every hour, whenever BaseCamp is reachable on your network. " +
                                "Nothing is sent until you enter BaseCamp's pairing code. This phone stays the only place your data is changed.",
                        ) { vm.setSyncEnabled(it) }
                        if (syncEnabled) {
                            val failed = syncStatus.startsWith("Couldn't")
                            Row(
                                Modifier.fillMaxWidth().padding(start = Spacing.md + 40.dp + Spacing.md, end = Spacing.md, bottom = Spacing.sm),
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
                        NavRow(
                            Icons.Rounded.Router, "Connection",
                            (if (autoDiscover) "Found automatically" + (if (savedHost.isBlank()) "" else " · backup $savedHost") else savedHost.ifBlank { "No address set" }) +
                                if (savedToken.isBlank()) " · no code set" else "",
                            onClick = { sheet = SettingsSheet.CONNECTION },
                        )
                    }
                }

                // ---- Updates -------------------------------------------------------------------------------------
                SectionHeader("Updates")
                AppCard {
                    Column(Modifier.padding(bottom = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        SettingRow(
                            Icons.Rounded.SystemUpdate, "BudgetSync ${installed.second}",
                            updateSummary,
                        ) {
                            InfoButton(
                                "App updates",
                                "BudgetSync looks for new versions on GitHub (api.github.com), at most once a day when automatic checks are on. " +
                                    "Nothing about you or your budget is sent. A new version installs over this app, so your entries, plans, " +
                                    "categories and settings are kept. The download is only installed if it is BudgetSync signed with the same key as this app.",
                            )
                        }
                        (update as? UpdateCheck.Failed)?.let {
                            Text(
                                it.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = Spacing.md),
                            )
                        }
                        updateError?.let {
                            Text(
                                it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = Spacing.md),
                            )
                        }
                        if (installing) {
                            val p = updateProgress
                            Column(Modifier.padding(horizontal = Spacing.md)) {
                                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    if (p != null) "Downloading ${(p * 100).toInt()}%" else "Downloading…",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        FlowRow(
                            Modifier.padding(horizontal = Spacing.md),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            OutlinedButton(onClick = { vm.checkForUpdate() }, enabled = !checking && !installing, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(if (checking) "Checking…" else "Check now")
                            }
                            if (update is UpdateCheck.Available) {
                                Button(
                                    onClick = { if (canInstall) vm.installUpdate() else { vm.explainInstallPermission(); Updater.openInstallPermissionSettings(ctx) } },
                                    enabled = !checking && !installing, modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Update") }
                            }
                        }
                        RowDivider()
                        SwitchRow(
                            Icons.Rounded.Refresh, "Check for updates automatically",
                            if (updateAuto) "Once a day, on Wi-Fi or mobile data" else "Off. Use Check now.", updateAuto,
                        ) { vm.setUpdateAuto(it) }
                        RowDivider()
                        Column(Modifier.padding(horizontal = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Text("Update source", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = updateSource == UpdateSource.GITHUB, onClick = { vm.setUpdateSource(UpdateSource.GITHUB) },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                                ) { Text("GitHub") }
                                SegmentedButton(
                                    selected = updateSource == UpdateSource.BASECAMP, onClick = { vm.setUpdateSource(UpdateSource.BASECAMP) },
                                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                                ) { Text("BaseCamp") }
                            }
                            Text(
                                if (updateSource == UpdateSource.GITHUB) "Official releases on GitHub (default)."
                                else "Builds served by BaseCamp on your local network. Set it up under BaseCamp sync, Connection.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // ---- Data and privacy ----------------------------------------------------------------------------
                SectionHeader("Data and privacy")
                AppCard {
                    NavRow(
                        Icons.Rounded.Description, "Message log",
                        "${if (trainingLog) "On" else "Off"} · $trainingCount message${if (trainingCount == 1) "" else "s"} kept on this phone",
                        onClick = { sheet = SettingsSheet.TRAINING },
                    )
                    RowDivider()
                    NavRow(
                        Icons.Rounded.Science, "Sample data",
                        if (sampleLoaded) "Loaded. Tap to remove it and everything it made." else "Fill the app with invented accounts and entries to explore it.",
                        onClick = { confirmSample = true },
                    )
                    RowDivider()
                    NavRow(
                        Icons.Rounded.SwapHoriz, "Import from old version",
                        if (importing) "Reading the backup…" else "Bring in everything from the earlier Budget Tracker app",
                        onClick = { if (!importing) pickBackup.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    )
                }

                // ---- About ---------------------------------------------------------------------------------------
                SectionHeader("About")
                AppCard {
                    SettingRow(
                        Icons.Rounded.Info, "BudgetSync",
                        "Version ${installed.second} · build ${installed.first}. A private budget tracker that reads your bank messages. Everything stays on this phone.",
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
        }
    }

    if (confirmSample) {
        AlertDialog(
            onDismissRequest = { confirmSample = false },
            title = { Text(if (sampleLoaded) "Clear sample data?" else "Load sample data?") },
            text = {
                Text(
                    if (sampleLoaded) "Removes the invented accounts, entries, budgets and waiting messages. Anything you added yourself stays."
                    else "Adds invented accounts, about two months of entries, budgets and a few items to review, so you can look around. " +
                        "You can remove them again here. It is only offered while the app has no entries of its own.",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmSample = false; if (sampleLoaded) vm.clearSampleData() else vm.loadSampleData() }) {
                    Text(if (sampleLoaded) "Clear" else "Load", color = if (sampleLoaded) MaterialTheme.colorScheme.error else Color.Unspecified)
                }
            },
            dismissButton = { TextButton(onClick = { confirmSample = false }) { Text("Cancel") } },
        )
    }

    importPreview?.let { p ->
        val date = if (p.manifest.createdAt > 0) {
            java.time.Instant.ofEpochMilli(p.manifest.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                .format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
        } else "an unknown date"
        AlertDialog(
            onDismissRequest = { BackupImport.discard(p); importPreview = null },
            title = { Text("Import from old version?") },
            text = {
                Text(
                    "Import ${p.entries} ${if (p.entries == 1) "entry" else "entries"}, ${p.accounts} account${if (p.accounts == 1) "" else "s"} " +
                        "and your settings from version ${p.manifest.appVersionName} (backed up on $date)? " +
                        "This replaces everything currently in this app. A copy of what is here now is kept on this phone. " +
                        "BudgetSync restarts when it is done.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    importPreview = null
                    scope.launch {
                        importing = true
                        try {
                            BackupImport.apply(ctx, p)
                        } catch (e: BackupException) {
                            BackupImport.discard(p)
                            snackbar.showSnackbar(e.message ?: "The import failed.")
                        } finally {
                            importing = false
                        }
                    }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { BackupImport.discard(p); importPreview = null }) { Text("Cancel") } },
        )
    }

    when (sheet) {
        SettingsSheet.CUSTOM_THEME -> CustomThemeSheet(vm, theme, onDismiss = { sheet = null })
        SettingsSheet.SENDERS -> SendersSheet(vm, onDismiss = { sheet = null })
        SettingsSheet.CARDS -> CardsSheet(vm, onDismiss = { sheet = null })
        SettingsSheet.REMINDER_TIME -> ReminderTimeDialog(reminderHour, onPick = { vm.setReminderHour(it) }, onDismiss = { sheet = null })
        SettingsSheet.CONNECTION -> ConnectionSheet(vm, savedHost, savedToken, autoDiscover, testingConnection, connectionTest, onDismiss = { sheet = null })
        SettingsSheet.TRAINING -> TrainingSheet(vm, trainingLog, trainingCount, onDismiss = { sheet = null })
        null -> {}
    }
}

/** 21 -> "9pm", 12 -> "12pm", 0 -> "12am". */
fun hourLabel(hour: Int): String = "${if (hour % 12 == 0) 12 else hour % 12}${if (hour < 12) "am" else "pm"}"

private fun categoryIconIncome(): ImageVector = categoryIcon(MainViewModel.INCOME)

/** "Dark · Ocean", "System · Wallpaper colours". */
private fun themeSummary(t: ThemeChoice): String {
    val name = when {
        t.dynamicColor && dynamicColorAvailable -> "Wallpaper colours"
        t.preset == Themes.CUSTOM -> "Custom"
        else -> (Themes.preset(t.preset) ?: Themes.EMERALD).name
    }
    return "${t.mode.label} · $name"
}

// ---- appearance -------------------------------------------------------------------------------------------------

/** Mode (System, Light, Dark), the colour themes as preview cards, Custom, and wallpaper colours on Android 12+. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceCard(vm: MainViewModel, theme: ThemeChoice, onCustom: () -> Unit) {
    val usingWallpaper = theme.dynamicColor && dynamicColorAvailable
    Column(Modifier.padding(vertical = Spacing.xs)) {
        SettingRow(Icons.Rounded.Contrast, "Mode", themeSummary(theme))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = Spacing.md).padding(bottom = Spacing.sm)) {
            ThemeMode.entries.forEachIndexed { i, mode ->
                SegmentedButton(
                    selected = theme.mode == mode, onClick = { vm.setThemeMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(mode.label, maxLines = 1) }
            }
        }
        RowDivider()
        SettingRow(
            Icons.Rounded.Palette, "Colour theme",
            if (usingWallpaper) "Wallpaper colours are on. Pick a theme to use it instead." else "Applies to every screen and the widget",
        )
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Themes.PRESETS.forEach { p ->
                ThemeCard(p, selected = !usingWallpaper && theme.preset == p.id) { vm.setThemePreset(p.id) }
            }
            val custom = Themes.custom(theme.accent, theme.bannerStart, theme.bannerEnd)
            ThemeCard(custom, selected = !usingWallpaper && theme.preset == Themes.CUSTOM, label = "Custom") {
                if (theme.preset != Themes.CUSTOM || usingWallpaper) vm.setCustomTheme(theme.accent, theme.bannerStart, theme.bannerEnd)
                onCustom()
            }
        }
        if (theme.preset == Themes.CUSTOM && !usingWallpaper) {
            RowDivider()
            NavRow(Icons.Rounded.Tune, "Custom colours", "Accent ${Themes.hex(Themes.custom(theme.accent).accent)} · " +
                if (theme.bannerStart == 0) "banner from the accent" else "own banner colours", onClick = onCustom)
        }
        if (dynamicColorAvailable) {
            RowDivider()
            SwitchRow(
                Icons.Rounded.Wallpaper, "Use wallpaper colours", if (usingWallpaper) "On · Android picks the colours" else "Off",
                theme.dynamicColor,
                infoTitle = "Wallpaper colours",
                info = "Android 12 and later can colour apps to match your wallpaper. Income, OVER and WATCH keep their own colours " +
                    "so they always mean the same thing. The widget keeps the theme picked above.",
            ) { vm.setDynamicColor(it) }
        }
    }
}

/** A small preview of a theme: its banner gradient with an accent dot, and its name. Selected shows a check mark. */
@Composable
private fun ThemeCard(spec: ThemeSpec, selected: Boolean, label: String = spec.name, onClick: () -> Unit) {
    val dark = LocalBrand.current.dark
    val scheme = spec.scheme(dark)
    Column(
        Modifier
            .width(88.dp)
            .clip(RoundedCornerShape(Corners.tile))
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(Corners.tile),
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "$label theme"; stateDescription = if (selected) "Selected" else "Not selected" }
            .padding(Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(Corners.chip))
                .background(Brush.linearGradient(listOf(Color(spec.bannerStart), Color(spec.bannerEnd)))),
        ) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(Spacing.sm).size(16.dp).clip(CircleShape)
                    .background(Color(scheme.primary)).border(1.5.dp, Color.White, CircleShape),
            )
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(Spacing.xs).size(20.dp).clip(CircleShape).background(Color.White),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = Color(spec.bannerStart)) }
            }
        }
        Text(
            label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.Bold else null,
            modifier = Modifier.padding(top = Spacing.xs, bottom = Spacing.xxs),
        )
    }
}

/** Names for the Custom swatches, in the order of [Themes.SWATCHES], so each is announced by name. */
private val SwatchNames = listOf(
    "Emerald", "Teal", "Cyan", "Sky", "Blue", "Indigo", "Violet", "Purple",
    "Orchid", "Raspberry", "Pink", "Burnt orange", "Ochre", "Moss", "Slate", "Charcoal",
)

/** Custom theme: an accent from the palette or the hue slider, and the banner either from the accent or two own colours. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomThemeSheet(vm: MainViewModel, theme: ThemeChoice, onDismiss: () -> Unit) {
    var accent by remember { mutableStateOf(theme.accent) }
    var start by remember { mutableStateOf(theme.bannerStart) }
    var end by remember { mutableStateOf(theme.bannerEnd) }
    var hue by remember { mutableFloatStateOf(Themes.hue(theme.accent)) }
    fun apply() = vm.setCustomTheme(accent, start, end)
    val spec = Themes.custom(accent, start, end)

    SettingsSheetFrame("Custom colours", onDismiss) {
        // live preview: the banner as screens show it
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Corners.card))
                .background(Brush.linearGradient(listOf(Color(spec.bannerStart), Color(spec.bannerEnd))))
                .padding(Spacing.lg),
        ) {
            Text("Left to spend", color = OnBannerMuted, style = MaterialTheme.typography.bodySmall)
            Text("4,250", color = OnBanner, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(Spacing.sm))
            Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = Spacing.md, vertical = Spacing.xs)) {
                Text("Accent", color = Color(spec.light.primary), style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(
            "Colours are adjusted where needed so text stays readable, and kept apart from income green and the over coral.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FieldLabel("Accent")
        SwatchGrid(selected = accent) { accent = it; hue = Themes.hue(it); apply() }
        FieldLabel("Or any hue")
        Slider(
            value = hue, valueRange = 0f..359f,
            onValueChange = { hue = it; accent = Themes.fromHsl(it, 0.7f, 0.40f) },
            onValueChangeFinished = { apply() },
            modifier = Modifier.semantics { contentDescription = "Accent hue" },
        )

        FieldLabel("Banner")
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilterChip(
                selected = start == 0, onClick = { start = 0; end = 0; apply() }, label = { Text("From the accent") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = start != 0,
                onClick = { if (start == 0) { start = spec.bannerStart; end = spec.bannerEnd; apply() } },
                label = { Text("Choose two colours") }, modifier = Modifier.heightIn(min = 48.dp),
            )
        }
        if (start != 0) {
            FieldLabel("Banner start")
            SwatchGrid(selected = start) { start = it; apply() }
            FieldLabel("Banner end")
            SwatchGrid(selected = if (end == 0) spec.bannerEnd else end) { end = it; apply() }
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Done") }
    }
}

/** The 16 curated swatches; the selected one has a check mark, not only a ring. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwatchGrid(selected: Int, onPick: (Int) -> Unit) {
    FlowRow(Modifier.selectableGroup()) {
        Themes.SWATCHES.forEachIndexed { i, c ->
            val isSelected = (selected and 0xFFFFFF) == (c and 0xFFFFFF)
            Box(
                Modifier.size(48.dp).selectable(isSelected, role = Role.RadioButton) { onPick(c) }
                    .semantics { contentDescription = SwatchNames.getOrElse(i) { Themes.hex(c) } },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                        .then(if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { if (isSelected) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = Color.White) }
            }
        }
    }
}

// ---- sheets and dialogs -----------------------------------------------------------------------------------------

/** A bottom sheet with a title that scrolls and stays above the keyboard and navigation bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheetFrame(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl)
                .navigationBarsPadding()
                .padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

/** The senders found in the inbox: tick your bank's, and choose the account each one's messages are about. */
@Composable
private fun SendersSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val senders by vm.senders.collectAsState()
    val found by vm.foundSenders.collectAsState()
    val senderAccounts by vm.senderAccounts.collectAsState()
    SettingsSheetFrame("Senders and accounts", onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Tick your bank's sender, then pick its account.", Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { vm.refreshSenders() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.xs))
                Text("Refresh")
            }
        }
        // the 60 most frequent, and always the ones ticked now or when the sheet opened (so one can be ticked again)
        val tickedAtFirst = remember { senders }
        val shown = (found + senders.filter { s -> found.none { SmsInboxScanner.sameSender(it, s) } })
            .filterIndexed { i, s -> i < 60 || (senders + tickedAtFirst).any { SmsInboxScanner.sameSender(it, s) } }
        if (shown.isEmpty()) {
            Text("No senders found in the inbox yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column {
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
                    // which account this sender's messages are about; a sender named after an account is guessed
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
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Done") }
    }
}

/** The hour of the evening reminder. */
@Composable
private fun ReminderTimeDialog(hour: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reminder time") },
        text = {
            Column(Modifier.selectableGroup()) {
                AlertRules.REMINDER_HOURS.forEach { h ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(hour == h, role = Role.RadioButton) { onPick(h); onDismiss() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = hour == h, onClick = null)
                        Text(hourLabel(h), Modifier.padding(start = Spacing.md), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Where to find BaseCamp: automatically on the Wi-Fi, a (backup) address, and the code; then save and test. */
@Composable
private fun ConnectionSheet(
    vm: MainViewModel, savedHost: String, savedToken: String, autoDiscover: Boolean, checking: Boolean, test: UpdateCheck?, onDismiss: () -> Unit,
) {
    var host by remember(savedHost) { mutableStateOf(savedHost) }
    var token by remember(savedToken) { mutableStateOf(savedToken) }
    SettingsSheetFrame("Connection to BaseCamp", onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            SwitchRow(
                Icons.Rounded.Wifi, "Find BaseCamp automatically", "Looks for it on whatever Wi-Fi you're on.", autoDiscover, inset = false,
            ) { vm.setAutoDiscover(it) }
        }
        OutlinedTextField(
            value = host, onValueChange = { host = it },
            label = { Text(if (autoDiscover) "Backup address (name or IP, with port)" else "Address (name or IP, with port)") },
            singleLine = true, shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = token, onValueChange = { token = it }, label = { Text("Pairing code (shown in BaseCamp's Settings)") },
            singleLine = true, shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { vm.saveConnection(host, token) }, enabled = !checking,
            shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(if (checking) "Working…" else "Save and test connection") }
        when (val u = test) {
            is UpdateCheck.Failed -> Text(u.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            is UpdateCheck.UpToDate, is UpdateCheck.Available -> Text("Connected to BaseCamp.", color = incomeColor(), style = MaterialTheme.typography.bodySmall)
            null -> {}
        }
    }
}

/** Keep the training log or not, export it, or clear it (with a confirmation). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainingSheet(vm: MainViewModel, trainingLog: Boolean, trainingCount: Int, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    SettingsSheetFrame("Message log", onDismiss) {
        Text(
            "Off by default. When on, keeps the text of every bank SMS from your ticked senders and every Telda notification " +
                "the app reads, what it made of each, and what you did in To review. Useful for reporting a message the app " +
                "misread. It stays on this phone until you export or clear it. One-time codes are masked; the BaseCamp code is " +
                "never included. Remove personal details before sharing an export.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.fillMaxWidth()) {
            SwitchRow(
                Icons.Rounded.Description, "Keep a message log",
                "$trainingCount message${if (trainingCount == 1) "" else "s"} kept on this phone.", trainingLog, inset = false,
            ) { vm.setTrainingLog(it) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Button(onClick = { vm.exportTraining { file -> TrainingExport.share(ctx, file) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Export") }
            OutlinedButton(onClick = { confirmClear = true }, enabled = trainingCount > 0, modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear") }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear the message log?") },
            text = { Text("All $trainingCount kept messages are deleted from this phone. Export first if you still need them.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearTraining() }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

// ---- accounts ---------------------------------------------------------------------------------------------------

/**
 * The user's accounts: each one's look (tap the badge), name, opening balance, usual category and whether it is the main
 * account (tap the star to make it so); drag the handle to change their order. Edit opens everything else (name, opening
 * balance, main account, usual category, order, remove). Add account is at the bottom.
 */
@Composable
private fun AccountsCard(vm: MainViewModel, categories: List<String>) {
    val settings by vm.accountSettings.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    val lastEdited = remember { arrayOfNulls<AccountSetting>(1) }
    var editingLook by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val hub = Accounts.hubOf(settings)

    // Drag to reorder. The rows stay where they are while one is held (moving them would drop the drag): the held row
    // follows the finger, the rows it passes slide out of its way, and the new order is saved on release and shown
    // ([dropped]) until the saved list comes back, so nothing jumps back for a moment.
    val haptics = LocalHapticFeedback.current
    var dropped by remember { mutableStateOf<List<String>?>(null) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var target by remember { mutableIntStateOf(0) }
    val heights = remember { HashMap<String, Int>() }
    val names = settings.map { it.name }
    LaunchedEffect(names) { dropped = null }
    val shown = (dropped ?: names).mapNotNull { n -> settings.firstOrNull { it.name == n } }
    val shownNames = shown.map { it.name }
    val from = dragging?.let { shownNames.indexOf(it) } ?: -1
    val heldHeight = dragging?.let { heights[it] } ?: 0

    /** Where the held row would land: past each neighbour once it has moved over half of it. */
    fun landing(offset: Float): Int {
        var to = from
        var passed = 0f
        if (offset > 0) {
            while (to + 1 < shownNames.size) {
                val h = heights[shownNames[to + 1]] ?: break
                if (offset > passed + h / 2f) { passed += h; to++ } else break
            }
        } else {
            while (to - 1 >= 0) {
                val h = heights[shownNames[to - 1]] ?: break
                if (-offset > passed + h / 2f) { passed += h; to-- } else break
            }
        }
        return to
    }
    fun startDrag(name: String) {
        dragging = name; dragOffset = 0f
        target = (dropped ?: settings.map { it.name }).indexOf(name)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    fun dragBy(dy: Float) {
        if (dragging == null) return
        dragOffset += dy
        val to = landing(dragOffset)
        if (to != target) { target = to; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
    fun endDrag() {
        val name = dragging ?: return
        val list = shownNames
        val start = list.indexOf(name)
        dragging = null; dragOffset = 0f
        if (start >= 0 && target != start) {
            val final = CategoryOrder.move(list, start, target)
            dropped = final; vm.setAccountOrder(final)
        }
    }
    /** How far a row that is not held moves to make room for the held one. */
    fun shiftOf(index: Int): Float = when {
        from < 0 -> 0f
        target > from && index in (from + 1)..target -> -heldHeight.toFloat()
        target < from && index in target until from -> heldHeight.toFloat()
        else -> 0f
    }
    // The drag handlers live as long as their row; these always reach this composition's functions and values.
    val onDragStart by rememberUpdatedState<(String) -> Unit> { startDrag(it) }
    val onDragBy by rememberUpdatedState<(Float) -> Unit> { dragBy(it) }
    val onDragEnd by rememberUpdatedState<() -> Unit> { endDrag() }

    Column(Modifier.padding(vertical = Spacing.xs)) {
        Row(Modifier.padding(start = Spacing.md, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Add your bank accounts, cards and wallets. Tap the star on the one your income arrives in to make it the " +
                    "main account, and drag the handle to change the order.",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            InfoButton(
                "Account balances",
                "Each balance is its opening balance plus every entry from its opening day on. Left to spend is all of them " +
                    "added up. The main account is where income is offered first, and money sent from it to another of your " +
                    "accounts is recognised as a transfer. An account named Cash receives cash (ATM) withdrawals. Tap an icon " +
                    "to change its look. Under Edit you can give an account a usual category: spending paid from it then " +
                    "starts in that category.",
            )
        }
        shown.forEachIndexed { index, s -> key(s.name) {
            val isHub = s.name == hub
            val held = s.name == dragging
            val actions = buildList {
                if (index > 0) add(CustomAccessibilityAction("Move up") { vm.moveAccount(s.name, -1); true })
                if (index < shown.size - 1) add(CustomAccessibilityAction("Move down") { vm.moveAccount(s.name, 1); true })
            }
            Column(
                Modifier
                    .onSizeChanged { heights[s.name] = it.height }
                    .zIndex(if (held) 1f else 0f)
                    .graphicsLayer { translationY = if (held) dragOffset else shiftOf(index) }
                    .background(if (held) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent),
            ) {
            RowDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .semantics { customActions = actions }
                    .heightIn(min = 64.dp)
                    .padding(start = Spacing.md, top = Spacing.xs, bottom = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountBadge(
                    s.name, size = 40.dp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClickLabel = "Change ${s.name} icon and colour", role = Role.Button) { editingLook = s.name },
                )
                Column(Modifier.weight(1f).padding(start = Spacing.md, end = Spacing.xs)) {
                    Text(s.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val day = runCatching { LocalDate.parse(s.openingDay) }.getOrNull()
                    Text(
                        listOfNotNull(
                            "Main account".takeIf { isHub },
                            "${moneyPrecise(s.openingBalance)} EGP from ${day?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) ?: s.openingDay}",
                            s.defaultCategory.ifBlank { null }?.let { "usually $it" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { if (!isHub) vm.setHubAccount(s.name) }) {
                    Icon(
                        if (isHub) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        if (isHub) "${s.name} is the main account" else "Make ${s.name} the main account",
                        tint = if (isHub) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { editing = s.name }) { Text("Edit") }
                Icon(
                    Icons.Rounded.DragHandle, "Reorder ${s.name}: drag, or use the actions menu",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(48.dp)
                        .padding(Spacing.md)
                        .pointerInput(s.name) {
                            detectDragGestures(
                                onDragStart = { onDragStart(s.name) },
                                onDrag = { change, amount -> change.consume(); onDragBy(amount.y) },
                                onDragEnd = { onDragEnd() },
                                onDragCancel = { onDragEnd() },
                            )
                        },
                )
            }
            }
        } }
        RowDivider()
        NavRow(Icons.Rounded.Add, "Add account", "A bank account, card, wallet or cash", chevron = false, onClick = { adding = true })
    }
    editingLook?.let { name ->
        AccountLookSheet(name, balance = null, onSave = { vm.setAccountLook(name, it) }, onDismiss = { editingLook = null })
    }
    editing?.let { name ->
        // Just after a rename the list still has the old name; keep the sheet open on what it showed until it catches up.
        val s = settings.firstOrNull { it.name == name } ?: lastEdited[0]
        lastEdited[0] = s
        if (s == null) editing = null
        else AccountEditSheet(
            vm, s, isHub = s.name == Accounts.hubOf(settings), index = settings.indexOf(s), count = settings.size, categories = categories,
            onRenamed = { editing = it }, onDismiss = { editing = null; lastEdited[0] = null },
        )
    }
    if (adding) {
        AccountNameDialog("Add account", "", onSave = { vm.addAccount(it) }, onDismiss = { adding = false })
    }
}

/** A dialog asking for an account name; [onSave] returns an error to show, or null to close. */
@Composable
private fun AccountNameDialog(title: String, initial: String, onSave: (String) -> String?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it; error = null }, label = { Text("Name") }, singleLine = true,
                isError = error != null, supportingText = error?.let { e -> { Text(e) } },
                shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { error = onSave(name); if (error == null) onDismiss() }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Everything about one account: name, opening balance, main account, usual category, order, remove. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountEditSheet(
    vm: MainViewModel, s: AccountSetting, isHub: Boolean, index: Int, count: Int, categories: List<String>,
    onRenamed: (String) -> Unit, onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    SettingsSheetFrame(s.name, onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            NavRow(Icons.Rounded.Edit, "Name", s.name, onClick = { renaming = true })
            val day = runCatching { LocalDate.parse(s.openingDay) }.getOrNull()
            NavRow(
                Icons.Rounded.AccountBalanceWallet, "Opening balance",
                "${moneyPrecise(s.openingBalance)} EGP from ${day?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) ?: s.openingDay}",
                onClick = { opening = true },
            )
            SwitchRow(
                Icons.Rounded.Star, "Main account", if (isHub) "Income is offered here first" else "Off", isHub, inset = false,
            ) { on -> if (on) vm.setHubAccount(s.name) }
        }
        FieldLabel("Usual category for ${s.name}")
        Text(
            "Spending paid from ${s.name} starts in this category, in To review and when you add an expense. You can still " +
                "change each one. With None, a place you have categorised before keeps its category.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilterChip(selected = s.defaultCategory.isBlank(), onClick = { vm.setAccountCategory(s.name, null) }, label = { Text("None") })
            categories.forEach { c ->
                FilterChip(
                    selected = s.defaultCategory.equals(c, ignoreCase = true), onClick = { vm.setAccountCategory(s.name, c) },
                    label = { Text(c) }, leadingIcon = { CategoryGlyph(c) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            OutlinedButton(onClick = { vm.moveAccount(s.name, -1) }, enabled = index > 0, modifier = Modifier.heightIn(min = 48.dp)) { Text("Move up") }
            OutlinedButton(onClick = { vm.moveAccount(s.name, 1) }, enabled = index < count - 1, modifier = Modifier.heightIn(min = 48.dp)) { Text("Move down") }
            OutlinedButton(onClick = { confirmDelete = true }, enabled = count > 1, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Remove", color = if (count > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
            }
        }
        deleteError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Done") }
    }
    if (renaming) {
        AccountNameDialog("Rename account", s.name, onSave = { n ->
            vm.renameAccount(s.name, n).also { if (it == null) onRenamed(n.trim()) }
        }, onDismiss = { renaming = false })
    }
    if (opening) {
        OpeningDialog(
            s.name, s.openingBalance, runCatching { LocalDate.parse(s.openingDay) }.getOrDefault(LocalDate.now()),
            onSave = { amount, d -> vm.setOpening(s.name, amount, d) }, onDismiss = { opening = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove ${s.name}?") },
            text = { Text("Only an account no entry uses can be removed. Its look and its sender and card links are forgotten.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch { vm.deleteAccount(s.name).let { e -> if (e == null) onDismiss() else deleteError = e } }
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Card and account numbers (last digits) and the account each one's messages go to. */
@Composable
private fun CardsSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val cards by vm.cardAccounts.collectAsState()
    SettingsSheetFrame("Cards and account numbers", onDismiss) {
        Text(
            "When a message names a card or account number (\"card ending 1234\"), it goes to the account linked here, " +
                "whichever bank sent it. A new number is linked the first time you confirm one of its messages.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (cards.isEmpty()) {
            Text("No numbers linked yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        cards.entries.sortedBy { it.key }.forEach { (ref, account) ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CreditCard, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Ending ••$ref", Modifier.weight(1f).padding(horizontal = Spacing.sm), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = { vm.setCardAccount(ref, null) }) { Text("Unlink") }
                }
                AccountChips(Accounts.normalize(account) ?: account, { vm.setCardAccount(ref, it) })
            }
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Done") }
    }
}


// ---- rows -------------------------------------------------------------------------------------------------------

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(horizontal = Spacing.md), color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * One setting: a tonal icon on the left, a title with its current value or a one-line summary under it, and an
 * optional control on the right. The value sits under the title, not beside it, so large fonts on narrow phones fit.
 */
@Composable
private fun SettingRow(
    icon: ImageVector, title: String, description: String?, modifier: Modifier = Modifier, inset: Boolean = true,
    warning: String? = null, maxLines: Int = 3, trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp).then(if (inset) Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm) else Modifier.padding(vertical = Spacing.sm)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TonalIcon(icon, MaterialTheme.colorScheme.primary, size = 40.dp, iconSize = 22.dp)
        Column(Modifier.weight(1f).padding(horizontal = Spacing.md)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            description?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
            }
            warning?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(Spacing.xs))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        trailing()
    }
}

/** A row that opens a sheet or dialog (with a chevron) or runs an action (without one). The whole row is the button. */
@Composable
private fun NavRow(
    icon: ImageVector, title: String, value: String?, warning: String? = null, chevron: Boolean = true,
    onClickLabel: String? = null, onClick: () -> Unit,
) {
    SettingRow(
        icon, title, value, warning = warning,
        modifier = Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick),
    ) {
        if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A setting with a switch on the right (the whole row toggles it) and, where the detail is really needed, a "?" that explains it. */
@Composable
private fun SwitchRow(
    icon: ImageVector, title: String, description: String?, checked: Boolean,
    infoTitle: String? = null, info: String? = null, inset: Boolean = true, onChange: (Boolean) -> Unit,
) {
    SettingRow(
        icon, title, description, inset = inset,
        modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
    ) {
        if (infoTitle != null && info != null) InfoButton(infoTitle, info)
        Switch(checked = checked, onCheckedChange = null)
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

/** "today at 14:05", "yesterday at 09:30" or "12 Mar at 18:00". */
private fun lastChecked(ms: Long): String {
    val at = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
    val time = at.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
    val today = java.time.LocalDate.now()
    return when (at.toLocalDate()) {
        today -> "today at $time"
        today.minusDays(1) -> "yesterday at $time"
        else -> at.format(DateTimeFormatter.ofPattern("d MMM", Locale.US)) + " at $time"
    }
}
