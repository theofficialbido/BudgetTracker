package com.bido.budgetsync.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.budgetsync.data.AccountApps
import com.bido.budgetsync.data.AccountEmoji
import com.bido.budgetsync.data.AccountLook
import com.bido.budgetsync.data.AccountLooks
import com.bido.budgetsync.data.AccountPhotos
import com.bido.budgetsync.data.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val KIND_LABELS = listOf(
    AccountLooks.KIND_ICON to "Icon", AccountLooks.KIND_EMOJI to "Emoji",
    AccountLooks.KIND_APP to "App", AccountLooks.KIND_PHOTO to "Photo",
)

/**
 * Bottom sheet to choose how an account looks: an icon, an emoji, another app's icon or a photo, with a live preview of
 * its tile. Opened from the account screen and from Settings, Accounts. Selection is shown by a ring and a check mark,
 * not by colour alone. A picked photo is only written to storage on Save.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountLookSheet(account: String, balance: Double?, onSave: (AccountLook) -> Unit, onDismiss: () -> Unit) {
    val current = accountLook(account)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember(account) { mutableStateOf(current.kind) }
    var icon by remember(account) { mutableStateOf(current.icon) }
    var color by remember(account) { mutableStateOf(current.color) }
    var emoji by remember(account) { mutableStateOf(current.emoji) }
    var emojiError by remember { mutableStateOf(false) }
    var app by remember(account) { mutableStateOf(current.app) }
    // A photo picked in this sheet and not saved yet, and whether the account already has one saved.
    var pickedPhoto by remember(account) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var photoError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf(false) }
    val storedPhoto = current.photoVersion > 0
    val hasPhoto = pickedPhoto != null || storedPhoto
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bmp = withContext(Dispatchers.IO) { AccountPhotos.decodeSquare(context, uri) }
            if (bmp != null) {
                pickedPhoto = bmp; photoError = null; kind = AccountLooks.KIND_PHOTO
            } else {
                photoError = "That image could not be opened."
            }
        }
    }

    val look = AccountLook(
        icon = icon, color = color, kind = kind,
        emoji = if (kind == AccountLooks.KIND_EMOJI) emoji else "",
        app = if (kind == AccountLooks.KIND_APP) app else "",
        photoVersion = if (kind == AccountLooks.KIND_PHOTO) (if (pickedPhoto != null) 1L else current.photoVersion) else 0L,
    )
    val canSave = when (kind) {
        AccountLooks.KIND_EMOJI -> emoji.isNotEmpty()
        AccountLooks.KIND_APP -> app.isNotEmpty()
        AccountLooks.KIND_PHOTO -> hasPhoto
        else -> true
    }
    val apps = if (kind == AccountLooks.KIND_APP) rememberLaunchableApps() else null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl)
                .navigationBarsPadding()
                .padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Text("$account look", style = MaterialTheme.typography.titleLarge)

            // Live preview: the tile as Home shows it.
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountTile(account, balance, look = look, photo = pickedPhoto?.asImageBitmap(), modifier = Modifier.width(112.dp))
                Spacer(Modifier.width(Spacing.lg))
                Text(
                    describe(look, apps) + " Shown on Home, in entries, chips and transfers.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                KIND_LABELS.forEachIndexed { i, (k, label) ->
                    SegmentedButton(
                        selected = kind == k, onClick = { kind = k },
                        shape = SegmentedButtonDefaults.itemShape(i, KIND_LABELS.size),
                        label = { Text(label, maxLines = 1, softWrap = false) },
                    )
                }
            }

            when (kind) {
                AccountLooks.KIND_ICON -> {
                    Text("Icon", style = MaterialTheme.typography.titleSmall)
                    IconGrid(icon, lookColor(look)) { icon = it }
                }
                AccountLooks.KIND_EMOJI -> {
                    Text("Emoji", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = emoji,
                        onValueChange = { typed ->
                            val found = AccountEmoji.accept(typed)
                            if (found.isNotEmpty() || typed.isEmpty()) { emoji = found; emojiError = false } else emojiError = true
                        },
                        label = { Text("Any single emoji") }, placeholder = { Text("Tap one below or type your own") },
                        singleLine = true, isError = emojiError,
                        supportingText = if (emojiError) ({ Text("Use one emoji, not letters or numbers.") }) else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    EmojiGrid(emoji, lookColor(look)) { emoji = it; emojiError = false }
                }
                AccountLooks.KIND_APP -> AppList(account, apps, app) { app = it }
                AccountLooks.KIND_PHOTO -> {
                    Text("Photo", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(if (hasPhoto) "Choose a different photo" else "Choose a photo", maxLines = 1)
                    }
                    Text(
                        photoError ?: "It is cropped to a square and kept small, on this phone only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (photoError != null) negativeColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (kind == AccountLooks.KIND_ICON || kind == AccountLooks.KIND_EMOJI) {
                Text(if (kind == AccountLooks.KIND_EMOJI) "Background colour" else "Colour", style = MaterialTheme.typography.titleSmall)
                ColorGrid(color, icon) { color = it }
            }

            if (saveError) Text("The photo could not be saved.", style = MaterialTheme.typography.bodySmall, color = negativeColor())

            // Wraps onto two lines at large font sizes instead of squeezing the buttons.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                TextButton(onClick = {
                    val d = AccountLooks.default(account)
                    kind = AccountLooks.KIND_ICON; icon = d.icon; color = d.color; emoji = ""; app = ""; pickedPhoto = null
                }) { Text("Use default", maxLines = 1) }
                OutlinedButton(onClick = onDismiss) { Text("Cancel", maxLines = 1) }
                Button(enabled = canSave, onClick = {
                    var saved = look
                    if (kind == AccountLooks.KIND_PHOTO) {
                        val bmp = pickedPhoto
                        if (bmp != null) {
                            val v = AccountPhotos.save(context, account, bmp)
                            if (v == 0L) { saveError = true; return@Button }
                            saved = look.copy(photoVersion = v)
                        }
                    }
                    onSave(saved)
                    onDismiss()
                }) { Text("Save", maxLines = 1) }
            }
        }
    }
}

/** A spoken and written summary of the chosen look. */
private fun describe(look: AccountLook, apps: List<InstalledApp>?): String = when (look.kind) {
    AccountLooks.KIND_EMOJI -> "Emoji ${look.emoji} on ${accountColorChoice(look.color).label.lowercase()}."
    AccountLooks.KIND_APP -> apps?.firstOrNull { it.packageName == look.app }?.let { "The ${it.label} app icon." } ?: "An app icon."
    AccountLooks.KIND_PHOTO -> "Your photo."
    else -> "${accountIconChoice(look.icon).label}, ${accountColorChoice(look.color).label.lowercase()}."
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconGrid(selectedIcon: String, tint: Color, onPick: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        AccountIconChoices.forEach { choice ->
            val selected = choice.id == selectedIcon
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(Corners.chip))
                    .background(if (selected) tint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .then(if (selected) Modifier.border(2.dp, tint, RoundedCornerShape(Corners.chip)) else Modifier)
                    .selectable(selected = selected, role = Role.RadioButton) { onPick(choice.id) }
                    .semantics { contentDescription = choice.label },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    choice.icon, contentDescription = null, modifier = Modifier.size(24.dp),
                    tint = if (selected) tint else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (selected) CheckDot(tint, Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmojiGrid(selectedEmoji: String, tint: Color, onPick: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        AccountEmoji.CHOICES.forEach { choice ->
            val selected = choice == selectedEmoji
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(Corners.chip))
                    .background(if (selected) tint.copy(alpha = 0.16f) else Color.Transparent)
                    .then(if (selected) Modifier.border(2.dp, tint, RoundedCornerShape(Corners.chip)) else Modifier)
                    .selectable(selected = selected, role = Role.RadioButton) { onPick(choice) }
                    .semantics { contentDescription = "Emoji $choice" },
                contentAlignment = Alignment.Center,
            ) {
                Text(choice, fontSize = 24.sp, maxLines = 1, softWrap = false)
                if (selected) CheckDot(tint, Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorGrid(selectedColor: String, icon: String, onPick: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        AccountColorChoices.forEach { choice ->
            val selected = choice.id == selectedColor
            val swatch = lookColor(AccountLook(icon, choice.id))
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .selectable(selected = selected, role = Role.RadioButton) { onPick(choice.id) }
                    .semantics { contentDescription = choice.label }
                    .border(2.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                    .padding(5.dp)
                    .clip(CircleShape)
                    .background(swatch),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp),
                        tint = if (swatch.luminance() > 0.4f) Color.Black else Color.White,
                    )
                }
            }
        }
    }
}

/** The phone's launchable apps, bank-like ones first and the best match for [account] marked "Suggested". */
@Composable
private fun AppList(account: String, apps: List<InstalledApp>?, selected: String, onPick: (String) -> Unit) {
    Text("App icon", style = MaterialTheme.typography.titleSmall)
    if (apps == null) {
        Text("Looking for apps...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (apps.isEmpty()) {
        Text("No apps found.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val ranked = remember(account, apps) { AccountApps.rank(account, apps) }
    val suggested = remember(account, apps) { AccountApps.suggested(account, apps)?.packageName }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp).selectableGroup()) {
        items(ranked, key = { it.packageName }) { a ->
            val isSelected = a.packageName == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(Corners.chip))
                    .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onPick(a.packageName) }
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val bmp = rememberAppIcon(a.packageName)
                Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    if (bmp != null) Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp))
                }
                Column(Modifier.weight(1f).padding(horizontal = Spacing.md)) {
                    Text(a.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (a.packageName == suggested) {
                        Text("Suggested for $account", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (isSelected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** A small check mark in a filled circle, marking the chosen item. */
@Composable
private fun CheckDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.padding(2.dp).size(16.dp).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(12.dp),
            tint = if (color.luminance() > 0.4f) Color.Black else Color.White,
        )
    }
}


/**
 * One account as a small tile: its badge, name and balance. Home shows the four side by side; the look picker uses one
 * as its live preview ([look], with [photo] for a picked photo not saved yet). The balance shrinks to fit rather than
 * being cut off.
 */
@Composable
fun AccountTile(
    account: String,
    balance: Double?,
    modifier: Modifier = Modifier,
    look: AccountLook = accountLook(account),
    photo: ImageBitmap? = null,
    onClick: (() -> Unit)? = null,
) {
    val description = if (balance == null) account else "$account, ${moneyPrecise(balance)} EGP"
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md)) {
            AccountBadge(account, size = 28.dp, look = look, photo = photo)
            Spacer(Modifier.size(Spacing.sm))
            Text(
                account, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (balance != null) {
                FitText(
                    moneyShort(balance), style = MaterialTheme.typography.titleSmall,
                    color = if (balance < -0.005) negativeColor() else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    val shape = RoundedCornerShape(Corners.tile)
    val m = modifier
        .clip(shape)
        .background(cardColor())
        .border(cardBorder(), shape)
        .semantics(mergeDescendants = true) { contentDescription = description }
    if (onClick != null) {
        Box(m.clickable(role = Role.Button, onClick = onClick)) { content() }
    } else {
        Box(m) { content() }
    }
}
