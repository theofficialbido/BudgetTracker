package com.bido.budgetsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bido.budgetsync.MainViewModel
import com.bido.budgetsync.data.Amounts
import com.bido.budgetsync.data.PendingSms
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(vm: MainViewModel, categories: List<String>, onBack: () -> Unit) {
    val pending by vm.pending.collectAsState()
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(
            Modifier.padding(bottom = pad.calculateBottomPadding()).imePadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                GradientHeader(
                    title = "To review",
                    subtitle = reviewSubtitle(pending),
                    onBack = onBack,
                )
            }
            if (pending.isEmpty()) {
                item(key = "empty") { EmptyState(Icons.Default.MarkEmailRead, "Nothing to review", "Spending and incoming money found in bank SMS show up here.") }
            }
            items(pending, key = { it.key }) { p ->
                PendingCard(
                    p, categories,
                    onConfirm = { amount, desc, cat -> vm.confirmPending(p, amount, desc, cat) },
                    onDismiss = { vm.dismissPending(p) },
                    modifier = Modifier.padding(horizontal = 16.dp).animateItem(),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingCard(
    p: PendingSms,
    categories: List<String>,
    onConfirm: (Double, String, String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var amount by remember(p.key) { mutableStateOf(java.math.BigDecimal.valueOf(p.amount).stripTrailingZeros().toPlainString()) }
    var description by remember(p.key) { mutableStateOf(if (p.incoming) incomingDescription(p) else p.merchant) }
    // Incoming money is always income. Spending messages are mostly unplanned, so they start on "Other" rather than
    // whatever category was added last.
    var category by remember(p.key) {
        mutableStateOf(if (p.incoming) MainViewModel.INCOME else categories.firstOrNull { it == "Other" } ?: categories.firstOrNull() ?: "Other")
    }
    val accent = if (p.incoming) categoryColor(MainViewModel.INCOME) else MaterialTheme.colorScheme.tertiary
    val value = Amounts.parse(amount)

    AppCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(if (p.incoming) Icons.Default.Payments else Icons.Default.Sms, null, tint = accent) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.sender, fontWeight = FontWeight.SemiBold)
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(p.receivedAt)),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    (if (p.incoming) "+" else "") + moneyPrecise(p.amount), fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    color = if (p.incoming) accent else MaterialTheme.colorScheme.onSurface,
                )
            }
            OutlinedTextField(
                value = amount, onValueChange = { amount = Amounts.clean(it) }, label = { Text("Amount (EGP)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = description, onValueChange = { description = it }, label = { Text(if (p.incoming) "Where is it from?" else "What was it?") },
                singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
            )
            if (p.incoming) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryGlyph(MainViewModel.INCOME)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (p.ipn) "Incoming IPN transfer, saved as Income" else "Incoming money, saved as Income",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { c ->
                        FilterChip(
                            selected = c == category, onClick = { category = c }, label = { Text(c) },
                            leadingIcon = { CategoryGlyph(c) },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onConfirm(value!!, description.trim(), category) },
                    enabled = value != null && value > 0,
                ) { Text(if (p.incoming) "Add as income" else "Confirm") }
                OutlinedButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

/** "3 bank messages detected, 1 incoming". */
private fun reviewSubtitle(pending: List<PendingSms>): String {
    if (pending.isEmpty()) return "All caught up"
    val incoming = pending.count { it.incoming }
    val base = "${pending.size} bank message${if (pending.size == 1) "" else "s"} detected"
    return if (incoming == 0) base else "$base, $incoming incoming"
}

/** The starting description for incoming money: who sent it, and whether it came by IPN. */
private fun incomingDescription(p: PendingSms): String = when {
    p.ipn && p.merchant.isNotBlank() -> "IPN from ${p.merchant}"
    p.ipn -> "IPN transfer"
    else -> p.merchant
}
