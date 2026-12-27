package com.jcwear.coach.ui.sky

import android.graphics.PixelFormat
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jcwear.coach.domain.sky.SceneParams
import com.jcwear.coach.domain.sky.SkyRegime
import com.jcwear.coach.domain.sky.SkyState
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.unit.Dp

/**
 * A page on the sky (lock plan steps 3-5): the renderer on a SurfaceView behind, today's sky at the clock's hour (re-set each
 * minute with the X1 fade; baked when it can be, RP3), tilt and reduced motion (RP4), the page's [scroll] handed to the renderer
 * (SC1, SG1), and the measured glass ([SkyGlass]) provided to [content] through [LocalSkyGlass]. [content] gets the page height.
 * Today's sky is the readiness weather for now (the one the bakes hold); the body's other layers need the bakes keyed on the
 * whole body first.
 */
@Composable
fun SkyHost(body: com.jcwear.coach.domain.sky.BodyInputs, scroll: ScrollState, goodBad: Boolean = true, content: @Composable BoxScope.(pageH: Dp) -> Unit) {
    // the frame: 412 CSS px wide at x2, as the prototype on a phone, with the view's own aspect; SurfaceFlinger scales it to the view
    // BL1: from the whole window (the decor view spans it, bars included), not this box: the box is measured once before edge to
    // edge takes effect and again after, which built a second renderer and asked for a bake at the stale frame size
    val root = androidx.compose.ui.platform.LocalView.current.rootView
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val frameH = if (root.width > 0) (824L * root.height / root.width).toInt() and 1.inv() else (824 * maxHeight.value / maxWidth.value).toInt() and 1.inv()
        key(frameH) { SkyPage(body, scroll, goodBad, frameH, maxHeight, content) }
    }
}

/** PF2: the sky page's frame for this window (as [SkyHost] works it out), known before the page shows. */
fun skyFrameH(activity: android.app.Activity): Int {
    val (w, h) = if (android.os.Build.VERSION.SDK_INT >= 30) activity.windowManager.currentWindowMetrics.bounds.let { it.width() to it.height() }
        else android.graphics.Point().also { @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.getRealSize(it) }.let { it.x to it.y }
    return (824L * h / w).toInt() and 1.inv()
}

/**
 * Sky pages draw edge to edge, as the boards (the 412 × 915 frame includes the status bar and the gesture area): the sky shows
 * behind the status bar, the tab bar's glass behind the gesture bar. Status and navigation icons follow the sky ink.
 */
@Composable
private fun EdgeToEdge(night: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    val window = remember(view) { generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
        .filterIsInstance<android.app.Activity>().firstOrNull()?.window }
    DisposableEffect(window) {
        val w = window ?: return@DisposableEffect onDispose {}
        val q = android.os.Build.VERSION.SDK_INT >= 29
        val status = w.statusBarColor; val nav = w.navigationBarColor; val enforced = q && w.isNavigationBarContrastEnforced
        val c = androidx.core.view.WindowCompat.getInsetsController(w, view)
        val lightStatus = c.isAppearanceLightStatusBars; val lightNav = c.isAppearanceLightNavigationBars
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
        w.statusBarColor = android.graphics.Color.TRANSPARENT; w.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (q) w.isNavigationBarContrastEnforced = false
        onDispose {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, true)
            w.statusBarColor = status; w.navigationBarColor = nav; if (q) w.isNavigationBarContrastEnforced = enforced
            c.isAppearanceLightStatusBars = lightStatus; c.isAppearanceLightNavigationBars = lightNav
        }
    }
    androidx.compose.runtime.SideEffect {
        window?.let { val c = androidx.core.view.WindowCompat.getInsetsController(it, view)
            c.isAppearanceLightStatusBars = !night; c.isAppearanceLightNavigationBars = !night }   // dark icons over the day sky
    }
}

@Composable
private fun SkyPage(body: com.jcwear.coach.domain.sky.BodyInputs, scroll: ScrollState, goodBad: Boolean, frameH: Int, pageH: Dp, content: @Composable BoxScope.(pageH: Dp) -> Unit) {
    val ctx = LocalContext.current
    // reduced motion (the system's "remove animations"): no live layer, no tilt, transitions a plain 1.2 s fade (the prototype's)
    // (debug builds: `adb shell setprop debug.sky.reduce 1` tries it without changing the phone's setting)
    val reduce = remember { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
        ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            try { Runtime.getRuntime().exec(arrayOf("getprop", "debug.sky.reduce")).inputStream.bufferedReader().readText().trim() == "1" } catch (_: Exception) { false }) }
    val renderer = remember { (SkyRenderer.take(824, frameH, 2f) ?: SkyRenderer(ctx.applicationContext, 824, frameH, 2f)).also { it.live = !reduce; it.reduceMotion = reduce } }
    val tiltSensor = remember { if (reduce) null else TiltSensor(ctx.applicationContext, renderer.tilt) }
    val glass = remember { SkyGlass(renderer, goodBad) }

    // the sky: today's readiness at the clock's hour, re-set every minute: baked, the hour follows the clock (one decode pass);
    // live, the renderer converges again only every ten minutes. Not baked yet: bake it now (in the background, short GPU bands),
    // and every night on the charger from now on (RP3)
    // BL1: the whole body's sky (sleep fog, HRV high cloud, activity, haze or rain), baked per keyframe hour
    // the day's body: the first shown today, kept through later syncs that only nudge it (SkyBakes.settle)
    val day = remember(body) { com.jcwear.coach.domain.sky.DaySky(SkyBakes.settle(ctx, body, LocalDate.now().toEpochDay().toInt())) }
    LaunchedEffect(day.id) {
        SkyBakes.remember(ctx, renderer.W, renderer.H, LocalDate.now().toEpochDay().toInt())
        SkyBakeWorker.bakeNow(ctx.applicationContext); SkyBakeWorker.scheduleNightly(ctx.applicationContext)
        while (true) {
            val date = LocalDate.now()
            val hour = skyHour(ctx)
            renderer.set(SceneParams.Input(day.liveSky(hour), hour, date.toEpochDay().toInt(), date.dayOfYear - 1 + hour / 24), fade = true, day = day)
            delay(60_000L - (System.currentTimeMillis() % 60_000L))
        }
    }
    LaunchedEffect(scroll) { snapshotFlow { scroll.value }.collect { renderer.setScroll(it * 412f / glass.rootSize.width.coerceAtLeast(1)) } }
    // PF9: the loading screen's dark stays over the page until the sky is behind it, then fades (1.5 s at most, if the sky fails)
    val cover = remember { androidx.compose.animation.core.Animatable(if (renderer.firstFrame.isCompleted) 0f else 1f) }
    LaunchedEffect(renderer) {
        kotlinx.coroutines.withTimeoutOrNull(1500) { renderer.firstFrame.await() }
        cover.animateTo(0f, androidx.compose.animation.core.tween(250))
    }
    val life = LocalLifecycleOwner.current
    DisposableEffect(life) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) { renderer.pause(); tiltSensor?.stop() } else if (e == Lifecycle.Event.ON_START) { renderer.resume(); tiltSensor?.start() }
        }
        life.lifecycle.addObserver(o)
        onDispose { life.lifecycle.removeObserver(o); tiltSensor?.stop(); glass.release(); renderer.stop() }
    }

    CompositionLocalProvider(LocalSkyGlass provides glass) {
    Box(Modifier.fillMaxSize().onGloballyPositioned { glass.rootSize = it.size }) {
        AndroidView({ c -> SurfaceView(c).apply {
            holder.setFormat(PixelFormat.RGBA_8888); holder.setFixedSize(renderer.W, renderer.H)
            holder.addCallback(object : SurfaceHolder.Callback {
                var started = false
                override fun surfaceCreated(h: SurfaceHolder) { if (!started) { started = true; renderer.start(h.surface) } else renderer.setSurface(h.surface) }
                override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}
                override fun surfaceDestroyed(h: SurfaceHolder) {}
            })
        } }, Modifier.fillMaxSize())
        EdgeToEdge(glass.look.night)
        content(pageH)
        if (cover.value > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = cover.value }.background(com.jcwear.coach.ui.HealthColors.BgDeep))
    }
    }
}

/**
 * The hour the sky pages show: the clock's. Debug builds: `adb shell setprop debug.sky.hour 21` shows that hour from the next
 * minute, the sky (with the X1 fade) and the pages' words alike.
 */
internal fun skyHour(ctx: android.content.Context): Double {
    val now = LocalTime.now()
    val dbg = if ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) null else
        try { Runtime.getRuntime().exec(arrayOf("getprop", "debug.sky.hour")).inputStream.bufferedReader().readText().trim().toDoubleOrNull() } catch (_: Exception) { null }
    return dbg ?: (now.hour + now.minute / 60.0)
}
