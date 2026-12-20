package app.budgetsync.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** One tab of the floating tab bar: its name and its icon, outlined and filled (shown while it is the current tab). */
data class TabItem(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val BAR_HEIGHT = 64.dp
private val BAR_MAX_WIDTH = 340.dp
private val BAR_SIDE = 20.dp
private val BAR_GAP = 12.dp
private const val INDICATOR_DARK = 0.13f
private const val INDICATOR_LIGHT = 0.07f
private const val SLIDE_MS = 280

/** Room the floating tab bar takes above the system navigation: tab screens add it below their last item and their buttons. */
val TabBarClearance = BAR_HEIGHT + BAR_GAP * 2

/** [TabBarClearance] on the three tab screens, 0 everywhere else. */
val LocalTabBarPadding = staticCompositionLocalOf { 0.dp }

/**
 * The floating tab bar (the same design as the GIU app's): a centred pill above the system navigation, with a lighter pill
 * that slides to the current tab. The current tab's icon is filled, in the theme's colour, with its name under it; the
 * others show only their outlined icon, and screen readers hear each name.
 */
@Composable
fun FloatingTabBar(tabs: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val position by animateFloatAsState(selected.toFloat(), tween(SLIDE_MS), label = "tab")
    val indicator = if (dark) Color.White.copy(alpha = INDICATOR_DARK) else Color.Black.copy(alpha = INDICATOR_LIGHT)
    Box(
        modifier
            .fillMaxWidth()

            .navigationBarsPadding()
            .padding(start = BAR_SIDE, end = BAR_SIDE, bottom = BAR_GAP),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .widthIn(max = BAR_MAX_WIDTH)
                .fillMaxWidth()
                .height(BAR_HEIGHT)
                .shadow(18.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), CircleShape)
                .padding(6.dp),
        ) {
            // the lighter pill, placed in the layout phase so it slides without recomposing the tabs
            Box(
                Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val unit = constraints.maxWidth / tabs.size.toFloat()
                        val placeable = measurable.measure(Constraints.fixed(unit.roundToInt(), constraints.maxHeight))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place((unit * position.coerceIn(0f, tabs.lastIndex.toFloat())).roundToInt(), 0)
                        }
                    }
                    .background(indicator, CircleShape),
            )
            Row(Modifier.fillMaxSize().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { i, tab ->
                    val isSelected = i == selected
                    val tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(i) }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            if (isSelected) tab.selectedIcon else tab.icon,
                            contentDescription = if (isSelected) null else tab.label,
                            tint = tint, modifier = Modifier.size(24.dp),
                        )
                        if (isSelected) {
                            Text(tab.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
