package com.jcwear.coach.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jcwear.coach.domain.sky.GlassRule

/**
 * Sky Glass (DESIGN.md): the tokens of the screens drawn on the sky, behind "Sky (preview)" until they replace Instrument.
 * Which glass, ink and good/bad pair a frame takes is measured over the rendered sky ([GlassRule]), never chosen here: these are
 * the values the rule picks from. Colour literals live here and in HealthColors only (ThemeContrastTest).
 */
object SkyColors {
    // the Calendar's sky glyphs (md1): the sun, a white cloud, a grey cloud (overcast, rain, storm); shape carries the meaning
    val GlyphSun = Color(0xFFFFC56B)
    val GlyphCloud = Color(0xFFFFFFFF)
    val GlyphGrey = Color(0xFFB9C6D3)
    // glass: day glass is white (22% or more, saturate 1.6); night glass takes the land's own hue (GlassRule.landTint), 22%
    val GlassDay = Color(0xFFFFFFFF)
    /** Day glass: no edge, a soft offset shadow in the ink's hue (0 10 28, and a 1 px contact shadow). */
    val GlassDayShadow = Color(0x1A0E2A43)    // ink #0E2A43 at 10%
    val GlassDayShadowNear = Color(0x0D0E2A43) // ink at 5%
    /** Night glass: a faint light edge (1 px inside, white 10%), a top highlight (white 8%), a black shadow at 12%. */
    val GlassNightEdge = Color(0x1AFFFFFF)
    val GlassNightEdgeTop = Color(0x14FFFFFF)
    val GlassNightShadow = Color(0x1F000000)
    val NavEdgeDay = Color(0x99FFFFFF)         // white at 60%
    val NavEdgeNight = Color(0x24FFFFFF)       // white at 14%

    // ink (GlassRule.INK_DAY / INK_NIGHT)
    val InkDayPrimary = Color(0xFF0E2A43)
    val InkDaySecondary = Color(0xFF2E4A62)
    val InkNightPrimary = Color(0xFFFFFFFF)
    val InkNightSecondary = Color(0xFFC9D7EA)
    val InkNightSky = Color(0xFFF2F6FB)

    // good / bad on the glass, the word always beside it (GlassRule.TONE_*)
    val GoodDay = Color(0xFF17703C); val BadDay = Color(0xFFB23A2E)
    val GoodDusk = Color(0xFF0E5A2C); val BadDusk = Color(0xFF8A2A20)
    val GoodNight = Color(0xFF7BE3A4); val BadNight = Color(0xFFFFA095)

    // the button over the sky: the first that reaches 3.1:1 against the sky behind it (GlassRule.BUTTON_FILLS)
    /** Settings' switches on the glass (SE1, NT1): the day blue, a lighter blue at night (the night button is white). */
    val ToggleNight = Color(0xFF5B8FD6)
    /** WT1's snackbar on the sky: solid ink at 94%, white text, a light-blue action. */
    val Snack = Color(0xF00E2A43); val SnackAction = Color(0xFFA8CBFF)
    val ButtonBlue = Color(0xFF0B5FA5); val ButtonPill = Color(0xFFFFFFFF); val ButtonPillInk = Color(0xFF0B3A66); val ButtonNavy = Color(0xFF082F5A)

    /** A packed 0xRRGGBB from [GlassRule], opaque. */
    fun rgb(c: Int) = Color(0xFF000000.toInt() or c)
}

/** Proportions (3.16, from the Samsung reference): radius 26, side margin 12, gap 12, no hairline. */
object SkyShapes {
    val Card = RoundedCornerShape(26.dp)
    val CardRadius = 26.dp
    val Margin = 12.dp
    val Gap = 12.dp
    /** The cards start on the grassy lip, 42% down the screen (horizon at 37%). */
    const val LIP = 0.42f
    /** Sky text keeps left of x 262 of 412 while the moon is up (20:00 to 05:45) and on a storm day (NT1, ST1, TW1). */
    const val SKY_TEXT_RIGHT = 262f / 412f
}

/**
 * The type of the boards, in sp at the 412 dp design frame; system Roboto (no new font). Nothing under 12 sp (PH1).
 * The hero is the readiness number, large and light, on the left of the sky, then its word and a detail line; no gauge.
 */
object SkyType {
    val Hero = TextStyle(fontSize = 89.sp, fontWeight = FontWeight.Light, lineHeight = 89.sp, letterSpacing = (-0.035).em)
    /** Sleep's hero (S1): a duration is wider than a score, so 72 sp keeps "7h 20m" left of the moon at night. */
    val HeroNight = TextStyle(fontSize = 72.sp, fontWeight = FontWeight.Light, lineHeight = 72.sp, letterSpacing = (-0.035).em)
    val HeroWord = TextStyle(fontSize = 23.sp, lineHeight = 29.sp)
    /** A measurement in a card (58 bpm): light, like the hero. */
    val Measure = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Light, lineHeight = 33.sp)
    /** A number being entered (WT1's weight). */
    val Entry = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.Light, lineHeight = 60.sp, letterSpacing = (-0.02).em)
    /** The sheets' 56 dp buttons. */
    val Button = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
    /** A tile's value (7h 20m). */
    val Value = TextStyle(fontSize = 29.sp, fontWeight = FontWeight.Medium, lineHeight = 36.sp)
    /** Coach's read of the day on the sky (CO1): one sentence, at most two lines, balanced. */
    val Read = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Light, lineHeight = 41.sp, letterSpacing = (-0.02).em, lineBreak = LineBreak.Heading)
    val Title = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Medium, lineHeight = 25.sp)
    val Body = TextStyle(fontSize = 15.sp, lineHeight = 21.sp)
    val BodyStrong = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
    val Unit = TextStyle(fontSize = 14.sp, lineHeight = 18.sp)
    /** A suggested question on a glass pill (CO1). */
    val Chip = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp)
    val Small = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp)
    /** Tile labels, legends, footnotes: the floor. */
    val Label = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
    const val MIN_SP = 12f
    val all = listOf(Hero, HeroNight, HeroWord, Measure, Entry, Button, Value, Read, Title, Body, BodyStrong, Unit, Chip, Small, Label)
}

/** Ink for one surface: primary and secondary text. */
data class SkyInk(val primary: Color, val secondary: Color)

/**
 * The glass a page draws, from one [GlassRule.Decision]: the cards' tint, strength and ink, good/bad on the glass (never on the
 * sky, TR2), the nav's strength, the sky text's ink and veil, the button over the sky. Before the first frame is measured: day
 * glass at 22% (the design's floor).
 */
data class SkyGlassLook(
    val night: Boolean, val tint: Color, val alpha: Float, val navAlpha: Float, val saturation: Float,
    val ink: SkyInk, val good: Color, val bad: Color,
    val skyInk: SkyInk, val veil: Color, val veilAlpha: Float, val buttonFill: Color, val buttonInk: Color
) {
    companion object {
        fun of(d: GlassRule.Decision): SkyGlassLook {
            val night = d.mode == GlassRule.Mode.NIGHT
            return SkyGlassLook(
                night, SkyColors.rgb(d.tint), d.alpha.toFloat(), d.navAlpha.toFloat(), if (night) 1f else 1.6f,
                SkyInk(SkyColors.rgb(d.ink.primary), SkyColors.rgb(d.ink.secondary)), SkyColors.rgb(d.tone.good), SkyColors.rgb(d.tone.bad),
                SkyInk(SkyColors.rgb(d.skyInk.sky), SkyColors.rgb(d.skyInk.secondary)), SkyColors.rgb(d.veilTint), d.veilAlpha.toFloat(),
                SkyColors.rgb(d.button?.fill ?: GlassRule.BUTTON_FILLS[0].fill), SkyColors.rgb(d.button?.ink ?: GlassRule.BUTTON_FILLS[0].ink)
            )
        }
        val DEFAULT = SkyGlassLook(
            false, SkyColors.GlassDay, .22f, .30f, 1.6f,
            SkyInk(SkyColors.InkDayPrimary, SkyColors.InkDaySecondary), SkyColors.GoodDay, SkyColors.BadDay,
            SkyInk(SkyColors.InkDayPrimary, SkyColors.InkDaySecondary), SkyColors.GlassDay, 0f, SkyColors.ButtonBlue, SkyColors.InkNightPrimary
        )
    }
}
