package com.jcwear.coach.ui

import com.jcwear.coach.domain.sky.GlassRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.graphics.toArgb

/** Sky Glass (DESIGN.md): the tokens are the approved values, no text under 12 sp, and the sky screens take their type from SkyType. */
class SkyTokensTest {
    private fun hex(c: androidx.compose.ui.graphics.Color) = c.toArgb() and 0xFFFFFF

    @Test
    fun noTextUnder12sp() {
        SkyType.all.forEach { assertTrue("${it.fontSize} is under the floor", it.fontSize.value >= SkyType.MIN_SP) }
    }

    /** PH1: the screens on the sky size text only through SkyType, so the floor above holds for all of them. */
    @Test
    fun skyScreensUseSkyType() {
        val raw = java.io.File("src/main/java/com/jcwear/coach/ui/sky").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { Regex("""fontSize\s*=\s*[0-9.]+\.sp""").containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), raw)
    }

    @Test
    fun inksAndTonesMatchTheGlassRule() {
        assertEquals(GlassRule.INK_DAY.primary, hex(SkyColors.InkDayPrimary))
        assertEquals(GlassRule.INK_DAY.secondary, hex(SkyColors.InkDaySecondary))
        assertEquals(GlassRule.INK_NIGHT.secondary, hex(SkyColors.InkNightSecondary))
        assertEquals(GlassRule.INK_NIGHT.sky, hex(SkyColors.InkNightSky))
        assertEquals(GlassRule.TONE_DAY, GlassRule.Tone(hex(SkyColors.GoodDay), hex(SkyColors.BadDay)))
        assertEquals(GlassRule.TONE_DUSK, GlassRule.Tone(hex(SkyColors.GoodDusk), hex(SkyColors.BadDusk)))
        assertEquals(GlassRule.TONE_NIGHT, GlassRule.Tone(hex(SkyColors.GoodNight), hex(SkyColors.BadNight)))
        assertEquals(GlassRule.BUTTON_FILLS.map { it.fill }, listOf(SkyColors.ButtonBlue, SkyColors.ButtonPill, SkyColors.ButtonNavy).map(::hex))
    }

    @Test
    fun proportions() {
        assertEquals(26f, SkyShapes.CardRadius.value)
        assertEquals(12f, SkyShapes.Margin.value)
        assertEquals(12f, SkyShapes.Gap.value)
        assertEquals(89f, SkyType.Hero.fontSize.value)
        assertEquals(androidx.compose.ui.text.font.FontWeight.Light, SkyType.Hero.fontWeight)
    }
}
