package app.budgetsync.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.budgetsync.data.SchemeColors
import app.budgetsync.data.ThemeChoice
import app.budgetsync.data.ThemeMode
import app.budgetsync.data.ThemeSpec
import app.budgetsync.data.Themes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// "Refined emerald" (1.17) is the default theme; since 1.18 the user can pick another one in Settings, Appearance.
// The colours themselves live in data/Themes.kt (pure, unit tested); here they become Compose colours and reach every
// screen through MaterialTheme.colorScheme and [LocalBrand].

/**
 * The theme's brand colours that are not Material roles: the banner gradient's two stops, and [accentOnWhite], the
 * accent as text on a white chip on the banner (at least 4.5:1 on white). Read it with `LocalBrand.current`.
 */
@Immutable
data class Brand(val bannerStart: Color, val bannerEnd: Color, val accentOnWhite: Color, val dark: Boolean) {
    val gradient: Brush = Brush.linearGradient(listOf(bannerStart, bannerEnd))
}

private fun brandOf(spec: ThemeSpec, dark: Boolean) =
    Brand(Color(spec.bannerStart), Color(spec.bannerEnd), Color(spec.light.primary), dark)

/** The current theme's brand colours; [BudgetTheme] provides them. Defaults to Emerald (e.g. in previews). */
val LocalBrand = staticCompositionLocalOf { brandOf(Themes.EMERALD, dark = false) }

/** The banner gradient of the current theme. */
val HeaderGradient: Brush
    @Composable @ReadOnlyComposable get() = LocalBrand.current.gradient

/** Text on the banner: the main colour, and a muted one for secondary lines (still ≥ 4.5:1 on every theme's gradient). */
val OnBanner = Color(Themes.ON_BANNER)
val OnBannerMuted = Color.White.copy(alpha = Themes.ON_BANNER_MUTED_ALPHA)

/** The soft coral used for "over" and negative amounts (light / dark theme / on the banner). The same in every theme. */
private val CoralLight = Color(Themes.OVER.first)
private val CoralDark = Color(Themes.OVER.second)
private val CoralOnBanner = Color(Themes.CORAL_ON_BANNER)

fun SchemeColors.toColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(primary), onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(if (dark) primaryContainer else primary),
        secondary = Color(secondary), onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary), onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
        error = Color(error), onError = Color(onError),
        background = Color(background), onBackground = Color(onBackground),
        surface = Color(surface), onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(primary),
        outline = Color(outline), outlineVariant = Color(outlineVariant),
        surfaceBright = Color(if (dark) surfaceContainerHighest else surface),
        surfaceDim = Color(if (dark) background else surfaceContainerHighest),
        surfaceContainerLowest = Color(surfaceContainerLowest), surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainer = Color(surfaceContainer), surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest),
    )
}

/** Whether [choice] draws dark right now. */
@Composable
fun isDarkFor(choice: ThemeChoice): Boolean = when (choice.mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** Wallpaper colours can be used (Android 12 and later). */
val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
/**
 * The type scale. Use these roles everywhere instead of raw sizes:
 * display (the one hero number on a screen), title (screen titles, section headers, card titles),
 * body (sentences), label (chips, captions, small figures).
 */
private val Base = Typography()
val AppTypography = Typography(
    displaySmall = Base.displaySmall.copy(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
    headlineSmall = Base.headlineSmall.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = Base.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
    titleSmall = Base.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = Base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = Base.labelLarge.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = Base.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = Base.labelSmall.copy(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

/** Spacing on a 4/8 dp grid. Screens use [Spacing.screen] at the sides and [Spacing.md] between cards. */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    /** Side margin of everything below the banner. */
    val screen = 16.dp
    /** Space to leave under the last item of a list that has a floating action button. */
    val fabClearance = 104.dp
}

/** Corner radii: cards 20, tiles and fields 16, chips 12, banner bottom 28. */
object Corners {
    val card = 20.dp
    val tile = 16.dp
    val chip = 12.dp
    val banner = 28.dp
}

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(Corners.chip),
    medium = RoundedCornerShape(Corners.tile),
    large = RoundedCornerShape(Corners.card),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * The app's theme: [choice] (mode, colour theme, custom colours, wallpaper colours) from Settings, Appearance.
 * Light or Dark from the user also wins over the phone's setting for library code that asks `isSystemInDarkTheme()`,
 * because the configuration seen inside is switched to match. Dialogs and sheets are windows of their own that go back to
 * the phone's configuration, so the app's colours ask `LocalBrand.current.dark` instead.
 */
@Composable
fun BudgetTheme(choice: ThemeChoice = ThemeChoice(), content: @Composable () -> Unit) {
    val dark = isDarkFor(choice)
    val spec = remember(choice.preset, choice.accent, choice.bannerStart, choice.bannerEnd) { Themes.resolve(choice) }
    val context = LocalContext.current
    val useDynamic = choice.dynamicColor && dynamicColorAvailable
    val scheme = when {
        useDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> spec.scheme(dark).toColorScheme(dark)
    }
    val brand = if (useDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // the banner follows the wallpaper too: a gradient made from its main colour, darkened until white text reads
        val wallpaperPrimary = dynamicLightColorScheme(context).primary.toArgb()
        remember(wallpaperPrimary) { brandOf(Themes.derive("wallpaper", "Wallpaper", wallpaperPrimary), dark) }.copy(dark = dark)
    } else brandOf(spec, dark)

    val config = LocalConfiguration.current
    val themedConfig = remember(config, dark) {
        Configuration(config).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        }
    }
    CompositionLocalProvider(LocalConfiguration provides themedConfig, LocalBrand provides brand) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}

private val CategoryPalette = listOf(
    Color(0xFF00897B), Color(0xFFF4511E), Color(0xFF3949AB), Color(0xFFFFA000),
    Color(0xFF8E24AA), Color(0xFF039BE5), Color(0xFFD81B60), Color(0xFF6D8B3A),
)

/**
 * Each category keeps one colour, picked from its name, so it reads the same on every screen. Income is always green; a
 * transfer between your own accounts is a neutral grey, since it is neither income nor spending.
 */
@Composable
fun categoryColor(category: String): Color = when {
    category.equals(app.budgetsync.MainViewModel.INCOME, ignoreCase = true) -> incomeColor()
    category.equals(app.budgetsync.MainViewModel.TRANSFER, ignoreCase = true) -> transferColor()
    else -> CategoryPalette[app.budgetsync.data.CategoryColors.index(category)]
}

/** Status colours that stay readable on the green banner: soft coral for over, warm yellow for watch. */
fun onBannerStatus(status: String): Color = when (status) {
    "OVER", "UNPLANNED" -> CoralOnBanner
    "WATCH" -> Color(0xFFFFD58A)
    else -> Color.White
}

/** The soft coral for negative amounts and "over", in the current theme. */
@Composable
fun negativeColor(): Color = if (LocalBrand.current.dark) CoralDark else CoralLight

/**
 * The gradient banner at the top of every screen. With [onBack] it shows a back arrow beside the title;
 * [actions] go on the right as small round buttons ([HeaderAction]); [content] is whatever the screen shows inside it.
 */
@Composable
fun GradientHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(HeaderGradient, RoundedCornerShape(bottomStart = Corners.banner, bottomEnd = Corners.banner))
            .statusBarsPadding()
            .padding(start = if (onBack != null) Spacing.xs else Spacing.lg, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xl),
    ) {
        Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = OnBanner)
                }
            }
            Column(Modifier.weight(1f).padding(start = if (onBack != null) Spacing.xs else 0.dp, end = Spacing.sm)) {
                Text(
                    title, color = OnBanner, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                subtitle?.let { Text(it, color = OnBannerMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxs), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        Column(Modifier.padding(start = if (onBack != null) Spacing.md else 0.dp, end = Spacing.sm), content = content)
    }
}

/** A compact round icon button for the banner (40 dp, 48 dp touch target). */
@Composable
fun HeaderAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.14f), contentColor = OnBanner),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

/** A quiet figure-over-label on the banner. */
@Composable
fun HeaderTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.White) {
    Column(
        modifier
            .background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(Corners.tile))
            .padding(vertical = Spacing.sm, horizontal = Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FitText(value, style = MaterialTheme.typography.titleMedium, color = valueColor)
        Text(label, color = OnBannerMuted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
fun HeaderTiles(vararg tiles: Triple<String, String, Color>) {
    Row(Modifier.fillMaxWidth().padding(top = Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        tiles.forEach { (label, value, color) -> HeaderTile(label, value, Modifier.weight(1f), color) }
    }
}

/** The slim progress bar used on the banner. Pass a [modifier] to place it (it fills the width it is given). */
@Composable
fun HeaderProgress(fraction: Float, color: Color = Color.White, modifier: Modifier = Modifier.padding(top = Spacing.lg)) {
    LinearProgressIndicator(
        progress = { fraction },
        modifier = modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
        color = color,
        trackColor = Color.White.copy(alpha = 0.22f),
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** The rounded progress bar used inside cards. */
@Composable
fun CardProgress(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { fraction },
        modifier = modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
        color = color,
        trackColor = color.copy(alpha = 0.16f),
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/**
 * One quiet line of figures joined with " · ", e.g. "0 in · 21 out · 32 days left". Use it instead of rows of tiles.
 */
@Composable
fun StatLine(parts: List<String>, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, style: TextStyle = MaterialTheme.typography.bodySmall) {
    Text(parts.filter { it.isNotBlank() }.joinToString(" · "), modifier = modifier, color = color, style = style)
}

/**
 * The header above a group of cards: a title and, optionally, one quiet text action on the right
 * (e.g. "Statistics"). The same everywhere: titleMedium, 8 dp above, sitting on the screen margin you pass in [modifier].
 */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp).padding(top = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (action != null && onAction != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs)) {
                Text(action, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** Kept for screens not yet moved to [SectionHeader]; looks the same. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = SectionHeader(text, modifier)

/** The colour of a plain card. */
@Composable
fun cardColor(): Color = MaterialTheme.colorScheme.surface

/** The hairline around cards: tonal, not a shadow, so cards look the same in light and dark. */
@Composable
fun cardBorder(): BorderStroke = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

/** The plain card every list item sits on: 20 dp corners, no shadow, a hairline edge. Pass [onClick] for a tappable card. */
@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Corners.card)
    val colors = CardDefaults.cardColors(containerColor = cardColor())
    val elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    if (onClick != null) {
        Card(onClick = onClick, shape = shape, colors = colors, elevation = elevation, border = cardBorder(), modifier = modifier.fillMaxWidth(), content = content)
    } else {
        Card(shape = shape, colors = colors, elevation = elevation, border = cardBorder(), modifier = modifier.fillMaxWidth(), content = content)
    }
}

/** An icon in a soft circle of its own colour. The building block for category, account and notice badges. */
@Composable
fun TonalIcon(icon: ImageVector, tint: Color, size: Dp = 40.dp, iconSize: Dp = size * 0.55f, contentDescription: String? = null) {
    Box(Modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** A tinted card for things that want attention: messages to review, an update, the month-end decision. */
@Composable
fun NoticeCard(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        shape = RoundedCornerShape(Corners.card),
        colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.10f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.md, bottom = Spacing.md), verticalAlignment = Alignment.Top) {
            TonalIcon(icon, tint, size = 36.dp, iconSize = 20.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f), content = content)
        }
    }
}

/**
 * A compact one-row notice: icon, a short title ("27 to review"), one line of subtitle, a chevron. The whole card is
 * the button, so keep the title short; it never wraps to a second line.
 */
@Composable
fun NoticeRow(icon: ImageVector, tint: Color, title: String, subtitle: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(Corners.card),
        colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.10f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = Spacing.md, end = Spacing.sm, top = Spacing.md, bottom = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            TonalIcon(icon, tint, size = 36.dp, iconSize = 20.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A small coloured pill, e.g. a category's status. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = Spacing.xs),
    )
}

/** A category name with its colour dot, like the tags in the ToDo app. */
@Composable
fun CategoryTag(name: String, modifier: Modifier = Modifier) {
    val color = categoryColor(name)
    Row(
        modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = Spacing.sm, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.size(7.dp).background(color, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * One line of text that shrinks (down to [minFontSize]) rather than wrap or cut off, for figures in narrow tiles.
 */
@Composable
fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleSmall,
    color: Color = Color.Unspecified,
    minFontSize: TextUnit = 10.sp,
) {
    // Keyed on the length, not the text, so an animated figure (same number of digits each frame) does not start over
    // and flicker; it only shrinks further if a wider figure stops fitting. Hidden only until the very first fit.
    var size by remember(text.length, style) { mutableStateOf(style.fontSize) }
    var ready by remember { mutableStateOf(false) }
    Text(
        text, color = color, style = style.copy(fontSize = size, lineHeight = TextUnit.Unspecified), maxLines = 1, softWrap = false,
        modifier = modifier.drawWithContent { if (ready) drawContent() },
        onTextLayout = { r ->
            if (r.hasVisualOverflow && size.value > minFontSize.value) size = (size.value * 0.9f).coerceAtLeast(minFontSize.value).sp
            else ready = true
        },
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier) {
    EmptyState(title, subtitle, modifier) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = emptyStateTint())
    }
}

@Composable
fun emptyStateTint(): Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)

@Composable
fun EmptyState(title: String, subtitle: String, modifier: Modifier = Modifier, icon: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = Spacing.xxl, vertical = Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon()
        Spacer(Modifier.height(Spacing.md))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.xs),
        )
    }
}
