package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemesTest {
    private fun hex(c: Int) = Themes.hex(c)

    private fun assertContrast(what: String, fg: Int, bg: Int, min: Double) {
        val r = Themes.contrast(fg, bg)
        assertTrue("$what: ${hex(fg)} on ${hex(bg)} is ${"%.2f".format(r)}:1, needs $min", r >= min - 1e-9)
    }

    /** Every pair of roles the app draws text with, in one mode. */
    private fun checkScheme(name: String, s: SchemeColors) {
        s.textSurfaces.forEach { bg ->
            assertContrast("$name onSurface", s.onSurface, bg, 4.5)
            assertContrast("$name onBackground", s.onBackground, bg, 4.5)
            assertContrast("$name onSurfaceVariant", s.onSurfaceVariant, bg, 4.5)
        }
        listOf(s.background, s.surface, s.surfaceContainerLow).forEach { bg ->
            assertContrast("$name primary as text", s.primary, bg, 4.5)
            assertContrast("$name error as text", s.error, bg, 4.5)
        }
        assertContrast("$name onPrimary", s.onPrimary, s.primary, 4.5)
        assertContrast("$name onPrimaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5)
        assertContrast("$name onSecondary", s.onSecondary, s.secondary, 4.5)
        assertContrast("$name onSecondaryContainer", s.onSecondaryContainer, s.secondaryContainer, 4.5)
        assertContrast("$name onTertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer, 4.5)
        assertContrast("$name onSurfaceVariant on surfaceVariant", s.onSurfaceVariant, s.surfaceVariant, 4.5)
    }

    private fun checkBanner(t: ThemeSpec) {
        listOf(t.bannerStart, t.bannerEnd).forEach { stop ->
            assertContrast("${t.id} banner text", Themes.ON_BANNER, stop, 4.5)
            assertContrast("${t.id} banner muted text", Themes.over(Themes.ON_BANNER, Themes.ON_BANNER_MUTED_ALPHA, stop), stop, 4.5)
            assertContrast("${t.id} banner coral", Themes.CORAL_ON_BANNER, stop, 3.0)
            assertContrast("${t.id} banner watch", Themes.WATCH_ON_BANNER, stop, 3.0)
        }
        // The light primary is used as text on the white segment of the banner's switcher (Add) and the widget buttons.
        assertContrast("${t.id} accent on white", t.light.primary, 0xFFFFFFFF.toInt(), 4.5)
    }

    @Test fun everyPresetIsReadableInLightAndDark() {
        assertTrue(Themes.PRESETS.size in 6..8)
        Themes.PRESETS.forEach { t ->
            checkScheme("${t.id} light", t.light)
            checkScheme("${t.id} dark", t.dark)
            checkBanner(t)
            println("${t.name}: accent ${hex(t.accent)} banner ${hex(t.bannerStart)}→${hex(t.bannerEnd)} " +
                "light primary ${hex(t.light.primary)} bg ${hex(t.light.background)} · dark primary ${hex(t.dark.primary)} bg ${hex(t.dark.background)} surface ${hex(t.dark.surface)}")
        }
    }

    @Test fun presetIdsAreUniqueAndEmeraldIsTheDefault() {
        assertEquals(Themes.PRESETS.size, Themes.PRESETS.map { it.id }.toSet().size)
        assertEquals("emerald", Themes.PRESETS.first().id)
        assertEquals(Themes.EMERALD, Themes.resolve(ThemeChoice()))
        assertEquals(Themes.EMERALD, Themes.resolve(ThemeChoice(preset = "gone")))
    }

    @Test fun emeraldIsExactlyThe117Look() {
        val e = Themes.EMERALD
        assertEquals("#1B7F5C", hex(e.light.primary))
        assertEquals("#166B4C", hex(e.bannerStart))
        assertEquals("#0C4760", hex(e.bannerEnd))
        assertEquals("#F4F7F5", hex(e.light.background))
        assertEquals("#6FD3A4", hex(e.dark.primary))
        assertEquals("#0E1412", hex(e.dark.background))
    }

    /** At least as far apart as 1.17's emerald already was from income green (ΔE 13.7 in dark). */
    @Test fun accentsStayDistinguishableFromStatusColours() {
        Themes.PRESETS.forEach { t ->
            for ((name, pair) in listOf("income" to Themes.INCOME, "over" to Themes.OVER)) {
                val dl = Themes.deltaE(t.light.primary, pair.first)
                val dd = Themes.deltaE(t.dark.primary, pair.second)
                assertTrue("${t.id} light primary vs $name ΔE $dl", dl >= 12)
                assertTrue("${t.id} dark primary vs $name ΔE $dd", dd >= 12)
            }
        }
    }

    @Test fun midnightIsBlackInDark() {
        val m = Themes.preset("midnight")!!
        assertEquals("#000000", hex(m.dark.background))
        assertTrue(Themes.luminance(m.dark.surface) < 0.005)
    }

    @Test fun aGreyCustomAccentGivesAGreyBannerAndSurfaces() {
        val t = Themes.custom(0xFF4E4E4E.toInt())
        listOf(t.bannerStart, t.bannerEnd, t.light.background, t.light.surfaceContainerHighest, t.dark.background, t.dark.surface).forEach {
            assertTrue("${hex(it)} should be grey", Themes.toHsl(it)[1] < 0.05f)
        }
    }

    @Test fun customThemesAreReadableForEverySwatchAndHue() {
        assertEquals(16, Themes.SWATCHES.size)
        val accents = Themes.SWATCHES + (0 until 360 step 15).flatMap { h ->
            listOf(Themes.fromHsl(h.toFloat(), 0.7f, 0.45f), Themes.fromHsl(h.toFloat(), 1f, 0.75f), Themes.fromHsl(h.toFloat(), 0.9f, 0.2f))
        } + listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF808080.toInt())
        accents.forEach { a ->
            val t = Themes.custom(a)
            checkScheme("custom ${hex(a)} light", t.light)
            checkScheme("custom ${hex(a)} dark", t.dark)
            checkBanner(t)
        }
        // pale or neon banner stops are darkened until white text on them is readable
        val t = Themes.custom(0xFF1565C0.toInt(), 0xFFFFFF00.toInt(), 0xFFB3E5FC.toInt())
        checkBanner(t)
    }

    @Test fun customAccentIsMovedOffIncomeAndCoralHues() {
        val green = Themes.fromHsl(Themes.hue(Themes.INCOME.first), 0.6f, 0.35f)
        val moved = Themes.distinctFromStatus(green)
        val gap = kotlin.math.abs(Themes.hue(moved) - Themes.hue(Themes.INCOME.first))
        assertTrue("moved by $gap", gap >= Themes.MIN_STATUS_HUE_GAP - 1)
        val blue = 0xFF1565C0.toInt()
        assertEquals(blue, Themes.distinctFromStatus(blue))
        val grey = 0xFF808080.toInt()
        assertEquals(grey, Themes.distinctFromStatus(grey))
    }

    @Test fun contrastMatchesWcagReferenceValues() {
        assertEquals(21.0, Themes.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
        assertEquals(1.0, Themes.contrast(0xFF777777.toInt(), 0xFF777777.toInt()), 0.0001)
        assertEquals(4.48, Themes.contrast(0xFF777777.toInt(), 0xFFFFFFFF.toInt()), 0.01)
    }

    @Test fun hslRoundTrips() {
        listOf(0xFF1B7F5C, 0xFFC2453A, 0xFF0B6BA8, 0xFF808080, 0xFFFFD58A).map { it.toInt() }.forEach { c ->
            val hsl = Themes.toHsl(c)
            val back = Themes.fromHsl(hsl[0], hsl[1], hsl[2])
            assertTrue("${hex(c)} → ${hex(back)}", Themes.deltaE(c, back) < 1.0)
        }
    }

    @Test fun ensureContrastOnlyChangesWhatFails() {
        val ok = 0xFF1B7F5C.toInt()
        assertEquals(ok, Themes.ensureContrast(ok, 0xFFFFFFFF.toInt(), 4.5))
        val pale = 0xFF9FE0C0.toInt()
        val fixed = Themes.ensureContrast(pale, 0xFFFFFFFF.toInt(), 4.5)
        assertTrue(Themes.contrast(fixed, 0xFFFFFFFF.toInt()) >= 4.5)
        assertTrue(Themes.contrast(fixed, 0xFFFFFFFF.toInt()) < 5.0)   // just enough, not black
        val dark = Themes.ensureContrast(0xFF203040.toInt(), 0xFF101418.toInt(), 4.5)
        assertTrue(Themes.contrast(dark, 0xFF101418.toInt()) >= 4.5)
    }

    @Test fun nearestPresetForTheWidget() {
        assertEquals("ocean", Themes.nearestPreset(0xFF0B6BA8.toInt()).id)
        assertEquals("graphite", Themes.nearestPreset(0xFF808080.toInt()).id)
    }
}
