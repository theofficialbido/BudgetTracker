package com.bido.budgetsync.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bido.budgetsync.data.AccountLook
import com.bido.budgetsync.data.AccountLooks

/**
 * Bottom sheet to choose an account's icon and colour, with a live preview of its tile. Opened from the account screen
 * and from Settings, Accounts. Selection is shown by a ring and a check mark, not by colour alone.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountLookSheet(account: String, balance: Double?, onSave: (AccountLook) -> Unit, onDismiss: () -> Unit) {
    val current = accountLook(account)
    var icon by remember(account) { mutableStateOf(current.icon) }
    var color by remember(account) { mutableStateOf(current.color) }
    val look = AccountLook(icon, color)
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
                AccountTile(account, balance, look = look, modifier = Modifier.width(112.dp))
                Spacer(Modifier.width(Spacing.lg))
                Text(
                    "${accountIconChoice(icon).label}, ${accountColorChoice(color).label.lowercase()}. Shown on Home, in entries, chips and transfers.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            Text("Icon", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                val tint = lookColor(look)
                AccountIconChoices.forEach { choice ->
                    val selected = choice.id == icon
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(Corners.chip))
                            .background(if (selected) tint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .then(if (selected) Modifier.border(2.dp, tint, RoundedCornerShape(Corners.chip)) else Modifier)
                            .selectable(selected = selected, role = Role.RadioButton) { icon = choice.id }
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

            Text("Colour", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                AccountColorChoices.forEach { choice ->
                    val selected = choice.id == color
                    val swatch = lookColor(AccountLook(icon, choice.id))
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .selectable(selected = selected, role = Role.RadioButton) { color = choice.id }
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

            // Wraps onto two lines at large font sizes instead of squeezing the buttons.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                TextButton(onClick = { val d = AccountLooks.default(account); icon = d.icon; color = d.color }) {
                    Text("Use default", maxLines = 1)
                }
                OutlinedButton(onClick = onDismiss) { Text("Cancel", maxLines = 1) }
                Button(onClick = { onSave(look); onDismiss() }) { Text("Save", maxLines = 1) }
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
 * as its live preview ([look]). The balance shrinks to fit rather than being cut off.
 */
@Composable
fun AccountTile(
    account: String,
    balance: Double?,
    modifier: Modifier = Modifier,
    look: AccountLook = accountLook(account),
    onClick: (() -> Unit)? = null,
) {
    val description = if (balance == null) account else "$account, ${moneyPrecise(balance)} EGP"
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md)) {
            AccountBadge(account, size = 28.dp, look = look)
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

