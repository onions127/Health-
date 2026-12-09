package com.jcwear.coach.ui.sky

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.jcwear.coach.domain.sky.GlassRule
import com.jcwear.coach.ui.SkyColors
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Sky Glass (DESIGN.md, lock plan step 4): one per page on the sky. Holds the renderer's blurred glass image and the glass
 * [look] that [GlassRule] measured on the renderer's last frame (mode, strength, ink, good/bad, the nav, the sky text, the button).
 * Cards, the nav and sky text read it through [LocalSkyGlass]; none chooses its own colours. [goodBad]: the page shows good/bad
 * colour on its glass (the glass then also holds that pair at the floor); false for pages without it, as Coach.
 */
class SkyGlass(private val renderer: SkyRenderer, private val goodBad: Boolean = true) {
    /** The glass image (1/8 frame, blurred, saturated for the mode), wrapped for Compose as each arrives; the last two kept open. */
    val frame = mutableIntStateOf(0)
    @Volatile var bitmap: ImageBitmap? = null; private set
    private val held = ArrayDeque<Image>()
    /** The page's size in px, which the glass image is stretched over. */
    var rootSize = IntSize(1, 1)
    /** The look in force; day glass at 22% until the first frame is measured. */
    var look by mutableStateOf(SkyGlassLook.DEFAULT); private set
    /** The last decision, for debug and tests on the device. */
    @Volatile var decision: GlassRule.Decision? = null; private set
    /** Where the sky text must keep left of (a fraction of the width): 262/412 while the moon is up, else the full width. */
    var skyTextRight by mutableStateOf(1f); private set

    /** False on Android 8–9: no glass image, the tint alone (lock plan §3). */
    val blurred = renderer.glassReader != null
    /** Android 8–9: the colour the glass image would show under the nav and under the sheets (GlassRule.backdrop). */
    var navUnder by mutableStateOf<androidx.compose.ui.graphics.Color?>(null); private set
    var sheetUnder by mutableStateOf<androidx.compose.ui.graphics.Color?>(null); private set
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    init {
        if (android.os.Build.VERSION.SDK_INT >= 29) renderer.glassReader?.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            val hb = img.hardwareBuffer ?: run { img.close(); return@setOnImageAvailableListener }
            val bm = Bitmap.wrapHardwareBuffer(hb, ColorSpace.get(ColorSpace.Named.SRGB)); hb.close()
            if (bm == null) { img.close(); return@setOnImageAvailableListener }
            held.addLast(img); while (held.size > 2) held.removeFirst().close()
            bitmap = bm.asImageBitmap(); frame.intValue++
        }, main)
        renderer.onSample = { f, hour -> worker.execute { decide(f, hour) } }
    }

    /** The glass for this frame, over the areas every sky page shares (cards from the lip, the nav, the header and hero text). */
    private fun decide(f: GlassRule.Frame, hour: Double) {
        val t0 = System.nanoTime()
        val hCss = (f.height * 412.0 / f.width).roundToInt().coerceAtMost(915)
        val moonUp = hour >= 20.0 || hour < 5.75
        val right = if (moonUp) (SkyShapes.SKY_TEXT_RIGHT * 412).toInt() else 392
        val d = GlassRule.decide(
            f, cards = listOf(GlassRule.Rect(12, (SkyShapes.LIP * hCss).toInt(), 400, hCss - 64)), nav = GlassRule.Rect(0, hCss - 64, 412, hCss),
            skyText = listOf(GlassRule.Rect(20, 12, right, 92), GlassRule.Rect(22, 108, right, 300)), forceMode = GlassRule.pinnedMode(hour), goodBad = goodBad,
            // Android 8–9 have no glass image: the tint sits on the sharp scene, so it is measured there (blur 0)
            blur = if (renderer.glassReader == null) 0.0 else GlassRule.GLASS_BLUR
        )
        Log.i("SkyGlass", "%.2f h: %s glass %.2f, ink sky %s, good/bad %.2f/%.2f, card text %.2f, sky text %.2f (%.0f ms)".format(
            hour, d.mode, d.alpha, d.skyMode, d.goodContrast, d.badContrast, d.cardSecondary, d.sky, (System.nanoTime() - t0) / 1e6))
        val l = SkyGlassLook.of(d)
        val under = if (blurred) null else listOf(GlassRule.Rect(0, hCss - 64, 412, hCss), GlassRule.Rect(0, (SkyShapes.LIP * hCss).toInt(), 412, hCss))
            .map { SkyColors.rgb(GlassRule.backdrop(f, it, l.saturation.toDouble())) }
        main.post { under?.let { navUnder = it[0]; sheetUnder = it[1] }; decision = d; look = l; skyTextRight = if (moonUp) SkyShapes.SKY_TEXT_RIGHT else 1f; renderer.setGlassSaturation(l.saturation) }
    }

    fun release() { renderer.onSample = null; worker.shutdownNow(); held.forEach { it.close() }; held.clear() }
}

val LocalSkyGlass = staticCompositionLocalOf<SkyGlass?> { null }

/** How strong a glass area is: a card, the nav (its own measured strength, at least 30%), or a sheet over the page. */
enum class GlassKind { CARD, NAV, SHEET }

/**
 * Draws Sky Glass behind this element: its own window of the blurred sky, the measured tint and strength, then the mode's edge
 * (day: a soft ink shadow; night: a faint light edge and a dark shadow). Without a [SkyGlass] (or before the first glass image)
 * the tint alone is drawn, at the same strength (the API 26–28 path, lock plan §3, gets its own measured strength later).
 * Reads the page's scroll only in the draw phase: no recomposition per scroll pixel.
 */
fun Modifier.skyGlass(glass: SkyGlass?, look: SkyGlassLook, kind: GlassKind = GlassKind.CARD, radius: Dp = SkyShapes.CardRadius,
    bottomStart: Dp = radius, bottomEnd: Dp = radius): Modifier {
    val me = object { var c: LayoutCoordinates? = null }
    return this.onGloballyPositioned { me.c = it }.drawBehind {
        glass?.frame?.intValue                                         // redraw on a new glass image (draw phase only)
        val r = CornerRadius(radius.toPx())
        // a chat bubble keeps one bottom corner tighter (its tail, CO1); every other glass is one radius
        val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, r, r, CornerRadius(bottomEnd.toPx()), CornerRadius(bottomStart.toPx()))) }
        val night = look.night
        if (kind != GlassKind.NAV) shadow(shape, night)
        clipPath(shape) {
            val img = glass?.bitmap; val pos = me.c?.takeIf { it.isAttached }?.positionInRoot()
            if (img != null && pos != null) translate(-pos.x, -pos.y) { drawImage(img, dstSize = glass.rootSize, filterQuality = FilterQuality.Low) }
            // the glass image hides what lies under the nav and the sheets; without it (Android 8–9) the colour it would show stands in
            if (glass?.blurred == false && kind != GlassKind.CARD)
                drawRect((if (kind == GlassKind.NAV) glass.navUnder else glass.sheetUnder) ?: look.tint)
            drawRect(look.tint.copy(alpha = if (kind == GlassKind.NAV) look.navAlpha else look.alpha))
            if (night) {
                drawPath(shape, SkyColors.GlassNightEdge, style = Stroke(2.dp.toPx()))     // 1 px inside (the outer half is clipped)
                translate(top = 1.dp.toPx()) { drawPath(shape, SkyColors.GlassNightEdgeTop, style = Stroke(1.dp.toPx())) }
            }
        }
    }
}

/** The glass's outer shadow, outside the shape only (a CSS box-shadow is never drawn under the box). */
private fun DrawScope.shadow(shape: Path, night: Boolean) = clipPath(shape, ClipOp.Difference) {
    val layers = if (night) listOf(Triple(SkyColors.GlassNightShadow, 10.dp, 28.dp)) else
        listOf(Triple(SkyColors.GlassDayShadowNear, 1.dp, 1.dp), Triple(SkyColors.GlassDayShadow, 10.dp, 28.dp))
    drawIntoCanvas { c ->
        for ((col, dy, blur) in layers) {
            val p = Paint().apply { color = Color.Black }
            // CSS blur 28 px is a Gaussian of sigma 14; Android's shadow radius r has sigma ~ .57735 r + .5
            p.asFrameworkPaint().setShadowLayer(((blur.toPx() / 2) - .5f) / .57735f, 0f, dy.toPx(), col.toArgb())
            c.nativeCanvas.drawPath(shape.asAndroidPath(), p.asFrameworkPaint())
        }
    }
}

/** A glass card: radius 26, its text in the measured ink, body type by default. Lay cards 12 dp from the sides, 12 dp apart. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    onClickLabel: String? = null, onClick: (() -> Unit)? = null, kind: GlassKind = GlassKind.CARD, content: @Composable () -> Unit
) {
    val glass = LocalSkyGlass.current
    val look = glass?.look ?: SkyGlassLook.DEFAULT
    // the glass (and its shadow) first, then the clip for the touch ripple
    val touch = if (onClick == null) Modifier else Modifier.clip(SkyShapes.Card).clickable(onClickLabel = onClickLabel, onClick = onClick)
    Box(modifier.skyGlass(glass, look, kind).then(touch).padding(padding)) {
        CompositionLocalProvider(LocalContentColor provides look.ink.primary, LocalTextStyle provides SkyType.Body, content = content)
    }
}

/** A tile on the glass: label, value, detail (the Today tiles of the boards). [good] colours the detail when it carries a verdict, the word always in it. */
@Composable
fun GlassTile(label: String, value: String, detail: String?, modifier: Modifier = Modifier, good: Boolean? = null) {
    val look = LocalSkyGlass.current?.look ?: SkyGlassLook.DEFAULT
    GlassCard(modifier) {
        Column {
            Text(label, style = SkyType.Label, color = look.ink.secondary)
            Text(value, style = SkyType.Value, modifier = Modifier.padding(top = 2.dp))
            if (detail != null) Text(detail, style = SkyType.Label, color = when (good) { true -> look.good; false -> look.bad; null -> look.ink.secondary })
        }
    }
}

/**
 * The hero on the sky (2026-11-19): the number large and light on the left, its word under it, a small detail line; no bar,
 * gauge or arc. In the measured sky ink; kept left of x 262 of 412 while the moon is up.
 */
@Composable
fun SkyHero(number: String, word: String, detail: String?, modifier: Modifier = Modifier) {
    val glass = LocalSkyGlass.current
    val look = glass?.look ?: SkyGlassLook.DEFAULT
    BoxWithConstraints(modifier) {
        Column(Modifier.padding(start = 20.dp).widthIn(max = maxWidth * (glass?.skyTextRight ?: 1f) - 20.dp)) {
            Text(number, style = SkyType.Hero, color = look.skyInk.primary)
            Text(word, style = SkyType.HeroWord, color = look.skyInk.primary, modifier = Modifier.padding(top = 6.dp))
            if (detail != null) Text(detail, style = SkyType.Body, color = look.skyInk.secondary, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** The button over the sky (WT1): the measured fill that reaches 3.1:1 against the sky behind it, 48 dp, an optional icon. */
@Composable
fun SkyButton(label: String, onClick: () -> Unit, icon: (@Composable (androidx.compose.ui.graphics.Color) -> Unit)? = null) {
    val look = LocalSkyGlass.current?.look ?: SkyGlassLook.DEFAULT
    androidx.compose.foundation.layout.Row(Modifier.heightIn(min = 48.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
        .drawBehind { drawRect(look.buttonFill) }.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
        .padding(horizontal = 18.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        icon?.let { it(look.buttonInk); androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp)) }
        Text(label, style = SkyType.BodyStrong, color = look.buttonInk)
    }
}
