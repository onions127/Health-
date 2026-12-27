package com.jcwear.coach.ui.sky

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.annotation.RequiresApi
import com.jcwear.coach.domain.sky.SceneParams
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * The live sky (lock plan step 3, renderer A): the prototype's shaders unchanged on GLES 3.0, driven by [SceneParams].
 *
 * Set up as the S21 spike proved it (SP1, 2026-11-27): the scene goes straight to a SurfaceView's surface; the glass backdrop
 * (the finished frame at 1/8, blurred 29 CSS px (GlassRule.GLASS_BLUR), saturate 1.6 by day, 1 at night) is one GPU image for Compose, sent only while the page scrolls
 * or the sky changes; at most one GPU frame in flight.
 *
 * Frames: a new sky converges over 24 jittered frames (shown as it sharpens), its clouds held still (a phone cannot afford the
 * prototype's drifting re-renders). Once converged, the wind, birds and stars move at 30 fps ([live]); a scroll re-composites
 * at once. [pause] stops all GPU work (the page is hidden).
 *
 * Bakes (RP3): when the day's sky is baked ([SkyBakes]) for the two keyframes around the hour, the slices are decoded from them
 * (blended in linear light by where the hour's light sits between theirs) instead of rendered: no 24-frame convergence, and the
 * hour can follow the clock for the cost of one decode pass. The near-cloud slice is rendered and baked 72 CSS px wider, and
 * slides into that room at 0.8 CSS px/s once shown (the prototype's baked drift). [offscreen]: no surfaces, for [bake] only.
 */
/** Debug builds: `adb shell setprop debug.sky.noglass 1` shows the Android 8–9 path (tint, no blurred glass image) on a newer phone. */
private fun noGlassDebug(ctx: Context) = (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
    try { Runtime.getRuntime().exec(arrayOf("getprop", "debug.sky.noglass")).inputStream.bufferedReader().readText().trim() == "1" } catch (_: Exception) { false }

class SkyRenderer(private val ctx: Context, val W: Int, val H: Int, private val dpr: Float, private val offscreen: Boolean = false) {
    val GW = W / 8; val GH = H / 8
    /** The glass image for Compose; API 29+ only (a GPU image Compose can draw). Android 8–9 get the tint without blur (lock plan §3). */
    val glassReader: ImageReader? = if (offscreen || android.os.Build.VERSION.SDK_INT < 29 || noGlassDebug(ctx)) null else ImageReader.newInstance(GW, GH, PixelFormat.RGBA_8888, 4,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)

    private val thread = HandlerThread("sky-gl").also { it.start() }
    private val h = Handler(thread.looper)
    @Volatile private var running = true
    @Volatile private var paused = false
    private val wake = Object()

    @Volatile var live = true
    @Volatile private var scrollCss = 0f
    @Volatile private var input: SceneParams.Input? = null
    @Volatile private var inputGen = 0
    /** Converged and showing (for tests and the first-frame handoff). */
    @Volatile var converged = false; private set
    @Volatile var lastError: String? = null; private set

    /** The sky is on the surface (PF9: the page stays covered until then, or its text sat on black). */
    val firstFrame = kotlinx.coroutines.CompletableDeferred<Unit>()

    /** Showing baked layers (true) or the live render (false); for the page's notes and tests. */
    @Volatile var playingBaked = false; private set

    fun start(out: Surface) { shown(true); if (warmed) setSurface(out) else h.post { try { init(out); loop() } catch (t: Throwable) { lastError = t.message ?: t.toString(); Log.e(TAG, "sky renderer failed", t) } } }
    /** PF2: set up without a surface (shaders, noise, targets) while the app loads its data; [start] then only hands the surface over. */
    private fun warm() { warmed = true; h.post { try { preload(); init(null); loop() } catch (t: Throwable) { lastError = t.message ?: t.toString(); Log.e(TAG, "sky renderer failed", t) } } }
    @Volatile private var warmed = false
    fun stop() { shown(false); running = false; poke(); h.post { release() }; thread.quitSafely(); loader.shutdownNow() }
    fun pause() { shown(false); paused = true; Log.i(TAG, "frames: ${frames[0]} full, ${frames[1]} band; tilt reached x %.2f y %.2f".format(tiltMax[0], tiltMax[1])) }
    private val tiltMax = FloatArray(2)
    fun resume() { shown(true); paused = false; poke() }
    /** The SurfaceView's new surface after the old one was destroyed (the app went to the background and came back): drawn into
     *  from the next pass of the loop. Without it the sky kept drawing into the dead surface and showed black (PF1). */
    fun setSurface(out: Surface) { newOut = out; poke() }
    @Volatile private var newOut: Surface? = null
    private var isShown = false
    private fun shown(v: Boolean) = synchronized(Companion) { if (!offscreen && v != isShown) { isShown = v; visiblePages += if (v) 1 else -1 } }
    /** A new sky (or hour, season, seed). [fade]: the X1 transition: the picture on screen holds until the new sky is complete
     *  (live: converged; baked: decoded), then fades out over 1.8 s (1.2 s with reduced motion). */
    fun set(i: SceneParams.Input, fade: Boolean = false, day: com.jcwear.coach.domain.sky.DaySky? = null) { input = i; inputDay = day; inputFade = fade; inputGen++; poke() }
    /** BL1: the day's body sky behind [input] (its bake set, and whether the bakes show this hour); null: [input]'s sky alone. */
    @Volatile private var inputDay: com.jcwear.coach.domain.sky.DaySky? = null
    @Volatile private var inputFade = false
    /** The tilt parallax: the page feeds the phone's angles ([Tilt.onAngles]); the renderer steps the spring on its full frames. */
    val tilt = Tilt()
    /** Reduced motion (the system's "remove animations"): the page sets it with [live] off; transitions become a 1.2 s fade. */
    @Volatile var reduceMotion = false
    /** The page's scroll in CSS px (412 wide): SC1 lifts and blurs the land. */
    /**
     * The finished frame at 1/4 for the glass rule (lock plan §3: the renderer reports what lies under the cards), with the hour it
     * shows. Sent on the renderer's thread once a new sky is complete (converged, decoded, faded in) and then once a minute, at rest
     * only (scroll 0: the rule's areas are the page at rest). Keep the callback short: hand the frame to another thread.
     */
    /** The glass's saturation: 1.6 under day glass, 1 under night glass (G2). A change re-sends the glass image. */
    fun setGlassSaturation(v: Float) { if (v != glassSat) { glassSat = v; glassDirty = true; poke() } }
    @Volatile private var glassSat = 1.6f
    @Volatile private var glassDirty = false
    @Volatile var onSample: ((com.jcwear.coach.domain.sky.GlassRule.Frame, Double) -> Unit)? = null
    fun setScroll(css: Float) { if (css != scrollCss) { scrollCss = css; touched(); poke() } }
    private fun poke() = synchronized(wake) { wake.notifyAll() }

    // ---------------------------------------------------------------- GL plumbing
    private lateinit var dpy: EGLDisplay; private lateinit var cfg: EGLConfig; private lateinit var eglCtx: EGLContext
    private lateinit var pbuf: EGLSurface; private lateinit var sceneSurf: EGLSurface; private lateinit var glassSurf: EGLSurface
    private fun now() = System.nanoTime()
    private fun ms(t0: Long) = (System.nanoTime() - t0) / 1e6

    private fun egl(out: Surface?) {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2); check(EGL14.eglInitialize(dpy, v, 0, v, 1))
        val attrs = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT_KHR */, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
        val cs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        check(EGL14.eglChooseConfig(dpy, attrs, 0, cs, 0, 1, n, 0) && n[0] > 0) { "no EGL config" }
        cfg = cs[0]!!
        eglCtx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        pbuf = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        if (out != null) {
            sceneSurf = EGL14.eglCreateWindowSurface(dpy, cfg, out, intArrayOf(EGL14.EGL_NONE), 0)
            glassReader?.let { glassSurf = EGL14.eglCreateWindowSurface(dpy, cfg, it.surface, intArrayOf(EGL14.EGL_NONE), 0) }
        }
        check(EGL14.eglMakeCurrent(dpy, pbuf, pbuf, eglCtx))
    }

    private fun asset(n: String) = ctx.assets.open("sky/$n").bufferedReader().readText()
    private fun shader(type: Int, src: String): Int { val s = GLES30.glCreateShader(type); GLES30.glShaderSource(s, src); GLES30.glCompileShader(s); return s }
    private fun checkProg(p: Int, fs: Int, name: String) {
        val st = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, st, 0)
        if (st[0] == 0) error("$name: " + GLES30.glGetShaderInfoLog(fs).ifBlank { GLES30.glGetProgramInfoLog(p) }.take(600))
    }
    private fun program(fsSrc: String, name: String): Int {
        val p = GLES30.glCreateProgram(); val fs = shader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
        GLES30.glAttachShader(p, shader(GLES30.GL_VERTEX_SHADER, VERT)); GLES30.glAttachShader(p, fs)
        GLES30.glBindAttribLocation(p, 0, "a"); GLES30.glLinkProgram(p); checkProg(p, fs, name); return p
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
    /** The noise file when it is whole (exactly [n] bytes), else null. */
    private fun readCache(f: File, n: Int): ByteBuffer? = if (f.length() != n.toLong()) null else try {
        java.io.FileInputStream(f).channel.use { ch -> val b = ByteBuffer.allocateDirect(n); while (b.hasRemaining()) if (ch.read(b) < 0) return null; b.flip(); b }
    } catch (_: Exception) { null }

    /** The scene programs from the program-binary cache when valid (a few ms), else compiled once and cached. */
    private fun scenePrograms(): Pair<Int, Int> {
        val srcs = listOf("SKY" to asset("SKY.glsl"), "LAND" to asset("LAND.glsl"))
        val dir = File(ctx.cacheDir, "sky-programs").also { it.mkdirs() }
        val key = { s: String -> MessageDigest.getInstance("SHA-1").digest((s + GLES30.glGetString(GLES30.GL_VERSION)).toByteArray()).joinToString("") { "%02x".format(it) }.take(16) }
        val fmts = IntArray(1); GLES30.glGetIntegerv(GLES30.GL_NUM_PROGRAM_BINARY_FORMATS, fmts, 0)
        if (fmts[0] > 0) {
            val ps = srcs.map { (n, s) ->
                val f = File(dir, "$n-${key(s)}.bin"); if (!f.exists()) return@map 0
                val bytes = f.readBytes(); val fmt = ByteBuffer.wrap(bytes, 0, 4).int
                val buf = ByteBuffer.allocateDirect(bytes.size - 4).order(ByteOrder.nativeOrder()); buf.put(bytes, 4, bytes.size - 4); buf.position(0)
                val p = GLES30.glCreateProgram(); GLES30.glProgramBinary(p, fmt, buf, bytes.size - 4)
                val st = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, st, 0)
                if (st[0] == 0) { GLES30.glDeleteProgram(p); f.delete(); 0 } else p
            }
            if (ps.all { it != 0 }) return ps[0] to ps[1]
        }
        val t0 = now()
        val built = srcs.map { (_, s) ->     // compile both before reading any status, so a driver that builds in parallel can
            val p = GLES30.glCreateProgram(); val fs = shader(GLES30.GL_FRAGMENT_SHADER, s)
            GLES30.glAttachShader(p, shader(GLES30.GL_VERTEX_SHADER, VERT)); GLES30.glAttachShader(p, fs)
            GLES30.glBindAttribLocation(p, 0, "a")
            GLES30.glProgramParameteri(p, GLES30.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GLES30.GL_TRUE)
            GLES30.glLinkProgram(p); p to fs
        }
        built.forEachIndexed { i, (p, fs) -> checkProg(p, fs, srcs[i].first) }
        Log.i(TAG, "scene programs compiled in ${"%.0f".format(ms(t0))} ms")
        if (fmts[0] > 0) built.forEachIndexed { i, (p, _) ->
            val len = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_PROGRAM_BINARY_LENGTH, len, 0)
            val buf = ByteBuffer.allocateDirect(len[0]).order(ByteOrder.nativeOrder()); val fmt = IntArray(1); val got = IntArray(1)
            GLES30.glGetProgramBinary(p, len[0], got, 0, fmt, 0, buf)
            val bytes = ByteArray(4 + got[0]); ByteBuffer.wrap(bytes).putInt(fmt[0]); buf.position(0); buf.get(bytes, 4, got[0])
            File(dir, "${srcs[i].first}-${key(srcs[i].second)}.bin").writeBytes(bytes)
        }
        return built[0].first to built[1].first
    }

    private class Tgt(val f: Int, val t: Int, val w: Int, val h: Int, val m: Int = 0)
    private var halfFloat = false
    private fun tex2D(w: Int, h: Int, fmt: String, mips: Boolean = false): Int {
        val t = IntArray(1); GLES30.glGenTextures(1, t, 0); GLES30.glActiveTexture(GLES30.GL_TEXTURE6); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        val lv = if (mips) 32 - Integer.numberOfLeadingZeros(maxOf(w, h)) else 1   // SC1: the land slices carry a mip chain for the scroll blur
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, lv, if (fmt == "u8" || !halfFloat) GLES30.GL_RGBA8 else GLES30.GL_RGBA16F, w, h)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR); GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE); GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return t[0]
    }
    private fun target(w: Int, h: Int, mat: String? = null, fmt: String = "f16", mips: Boolean = false): Tgt {
        val t = tex2D(w, h, fmt, mips); val f = IntArray(1); GLES30.glGenFramebuffers(1, f, 0); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, f[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, t, 0)
        var m = 0
        if (mat != null) {   // second target: the wind material (land) or a pad (sky), one render-target layout for all four slices
            m = tex2D(w, h, if (mat == "pad") "u8" else fmt, mips && mat != "pad")
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT1, GLES30.GL_TEXTURE_2D, m, 0)
            GLES30.glDrawBuffers(2, intArrayOf(GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_COLOR_ATTACHMENT1), 0)
        }
        val st = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        check(st == GLES30.GL_FRAMEBUFFER_COMPLETE) { "framebuffer ${w}x$h $fmt incomplete: 0x${Integer.toHexString(st)}" }
        return Tgt(f[0], t, w, h, m)
    }

    // ---------------------------------------------------------------- uniforms: by name, typed from the program itself
    private class U(val loc: Int, val type: Int, val size: Int)
    private val uni = HashMap<Int, HashMap<String, U>>()
    private fun uniforms(p: Int): HashMap<String, U> = uni.getOrPut(p) {
        val m = HashMap<String, U>(); val n = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_ACTIVE_UNIFORMS, n, 0)
        val len = IntArray(1); val size = IntArray(1); val type = IntArray(1); val name = ByteArray(256)
        for (i in 0 until n[0]) {
            GLES30.glGetActiveUniform(p, i, name.size, len, 0, size, 0, type, 0, name, 0)
            val s = String(name, 0, len[0]).removeSuffix("[0]")
            m[s] = U(GLES30.glGetUniformLocation(p, s), type[0], size[0])
        }
        m
    }
    private fun loc(p: Int, n: String) = uniforms(p)[n]?.loc ?: -1
    /** Sets every value the program has; names it lacks (optimised out) are skipped. */
    private fun apply(p: Int, vals: Map<String, DoubleArray>, ints: Map<String, IntArray> = emptyMap()) {
        GLES30.glUseProgram(p); val us = uniforms(p)
        for ((n, v) in vals) {
            val u = us[n] ?: continue; val f = FloatArray(v.size) { v[it].toFloat() }
            when (u.type) {
                GLES30.GL_FLOAT -> GLES30.glUniform1fv(u.loc, f.size, f, 0)
                GLES30.GL_FLOAT_VEC2 -> GLES30.glUniform2fv(u.loc, f.size / 2, f, 0)
                GLES30.GL_FLOAT_VEC3 -> GLES30.glUniform3fv(u.loc, f.size / 3, f, 0)
                GLES30.GL_FLOAT_VEC4 -> GLES30.glUniform4fv(u.loc, f.size / 4, f, 0)
                else -> Log.w(TAG, "uniform $n: type 0x${Integer.toHexString(u.type)}")
            }
        }
        for ((n, v) in ints) { val u = us[n] ?: continue; if (u.type == GLES30.GL_INT_VEC2) GLES30.glUniform2iv(u.loc, 1, v, 0) else GLES30.glUniform1iv(u.loc, v.size, v, 0) }
    }
    private fun u1(p: Int, n: String, v: Float) = GLES30.glUniform1f(loc(p, n), v)
    private fun u2(p: Int, n: String, a: Float, b: Float) = GLES30.glUniform2f(loc(p, n), a, b)
    private fun u1i(p: Int, n: String, v: Int) = GLES30.glUniform1i(loc(p, n), v)

    // ---------------------------------------------------------------- the scene
    private var pSky = 0; private var pLand = 0; private var pD = 0; private var pB = 0; private var pBl = 0; private var pF = 0; private var pC = 0; private var pR = 0; private var pG = 0; private var pX = 0; private var pSB = 0
    private lateinit var slices: List<Tgt>; private lateinit var acc: Tgt; private lateinit var a: Tgt; private lateinit var b: Tgt
    private lateinit var c: Tgt; private lateinit var d: Tgt; private lateinit var r: Tgt; private lateinit var fin: Tgt; private lateinit var old: Tgt
    private lateinit var g2: Tgt; private lateinit var g4: Tgt; private lateinit var g8: Tgt; private lateinit var g8b: Tgt
    private lateinit var sb4: Tgt; private lateinit var sb4t: Tgt; private lateinit var g16: Tgt; private lateinit var g16b: Tgt
    private var margin = 0
    private lateinit var smp: Tgt
    private var sampleWanted = false; private var sampledAt = 0L
    /** [onSample] when one is due: the sky complete, no fade running, the page at rest. glReadPixels waits for the GPU (once a minute).
     *  [early] (PF4): a live sky's 2nd frame already has its colours (the rest only sharpens), so the glass is measured then too,
     *  not ~6 s later at convergence; the converged frame is measured again. */
    private fun maybeSample(scroll: Float, early: Boolean = false) {
        val cb = onSample ?: return
        if ((!converged && !early) || trn != null || scroll != 0f || !(sampleWanted || ms(sampledAt) > 60_000)) return
        val hour = input?.hour ?: return
        val t = now()
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fin.f); GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, smp.f)
        GLES30.glBlitFramebuffer(0, 0, W, H, 0, 0, smp.w, smp.h, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_LINEAR)
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, smp.f)
        val buf = ByteBuffer.allocateDirect(smp.w * smp.h * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, smp.w, smp.h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        val px = IntArray(smp.w * smp.h)
        for (y in 0 until smp.h) { val row = (smp.h - 1 - y) * smp.w * 4   // GL rows run bottom-up; the frame is top row first
            for (x in 0 until smp.w) { val o = row + x * 4
                px[y * smp.w + x] = ((buf.get(o).toInt() and 0xFF) shl 16) or ((buf.get(o + 1).toInt() and 0xFF) shl 8) or (buf.get(o + 2).toInt() and 0xFF) } }
        sampleWanted = early; sampledAt = now()
        Log.i(TAG, "sample for the glass: ${smp.w}x${smp.h} at %.2f h in %.1f ms".format(hour, ms(t)))
        cb(com.jcwear.coach.domain.sky.GlassRule.Frame(px, smp.w, smp.h), hour)
    }
    /** The near-cloud slice's drift room (72 CSS px): rendered and baked, slid into once shown (the prototype's DRIFT_ROOM). */
    private val E = Math.round(72 * dpr)
    private val t0 = System.nanoTime()
    private fun secs() = (System.nanoTime() - t0) / 1e9f
    private var prm: SceneParams.Out? = null

    private fun init(out: Surface?) {
        val tAll = now()
        egl(out)
        val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
        halfFloat = ext.contains("GL_EXT_color_buffer_half_float") || ext.contains("GL_EXT_color_buffer_float")
        val vb = IntArray(1); GLES30.glGenBuffers(1, vb, 0); GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vb[0])
        val tri = floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, tri.size * 4, direct(tri), GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        noise()
        val (s, l) = scenePrograms(); pSky = s; pLand = l
        pB = program(asset("BRIGHT.glsl"), "BRIGHT"); pBl = program(asset("BLUR.glsl"), "BLUR"); pF = program(asset("FINAL.glsl"), "FINAL")
        pC = program(asset("COMPOSE.glsl"), "COMPOSE"); pR = program(asset("RAYS.glsl"), "RAYS"); pG = program(GLASS, "GLASS"); pSB = program(SKYBLUR, "SKYBLUR")
        pD = program(asset("DECODE.glsl"), "DECODE"); pX = program(asset("XF.glsl"), "XF")
        // the scene's samplers: noise 0-2, trees 15 (as the prototype)
        listOf(pSky, pLand).forEach { p -> GLES30.glUseProgram(p); u1i(p, "uShape", 0); u1i(p, "uDetail", 1); u1i(p, "uWeather", 2); u1i(p, "uTreeTex", 15) }
        margin = Math.ceil(28.0 * dpr).toInt()
        slices = newSlices()
        acc = target(W, H); val q = { n: Int -> intArrayOf(maxOf(1, (W + n - 1) / n), maxOf(1, (H + n - 1) / n)) }
        a = target(q(4)[0], q(4)[1]); b = target(q(4)[0], q(4)[1]); c = target(q(16)[0], q(16)[1]); d = target(q(16)[0], q(16)[1]); r = target(q(4)[0], q(4)[1])
        fin = target(W, H, null, "u8"); old = target(W, H, null, "u8")
        smp = target(W / 4, H / 4, null, "u8")
        sb4 = target(W / 4, H / 4, null, "u8"); sb4t = target(W / 4, H / 4, null, "u8"); g16 = target(W / 16, H / 16, null, "u8"); g16b = target(W / 16, H / 16, null, "u8")
        g2 = target(W / 2, H / 2, null, "u8"); g4 = target(W / 4, H / 4, null, "u8"); g8 = target(GW, GH, null, "u8"); g8b = target(GW, GH, null, "u8")
        Log.i(TAG, "init ${"%.0f".format(ms(tAll))} ms (half-float targets $halfFloat)")
    }

    private fun direct(f: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().also { it.put(f); it.position(0) }
    /**
     * The cloud noise (units 0-2: 128³ shape, 64³ detail, 512² weather map). GEN.glsl has no seed, so it is the same on every
     * open: generated once (~0.8 s on the S21), read back and kept in the cache folder (~21 MB at half float), then loaded (PF3).
     */
    private fun noise() {
        val t0 = now(); val src = asset("GEN.glsl")
        val ifmt = if (halfFloat) GLES30.GL_RGBA16F else GLES30.GL_RGBA8; val ty = if (halfFloat) GLES30.GL_HALF_FLOAT else GLES30.GL_UNSIGNED_BYTE
        val px = if (halfFloat) 8 else 4
        val dims = listOf(intArrayOf(128, 128, 128), intArrayOf(64, 64, 64), intArrayOf(512, 512, 1))
        val bytes = dims.map { it[0] * it[1] * it[2] * px }
        val file = File(File(ctx.cacheDir, "sky-noise").also { it.mkdirs() }, "noise-${sha1(src + GLES30.glGetString(GLES30.GL_VERSION) + halfFloat)}.bin")
        val cached = readCache(file, bytes.sum())
        val tex = IntArray(3); GLES30.glGenTextures(3, tex, 0)
        dims.forEachIndexed { i, d ->
            val tg = if (i < 2) GLES30.GL_TEXTURE_3D else GLES30.GL_TEXTURE_2D
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i); GLES30.glBindTexture(tg, tex[i])
            val data = cached?.duplicate()?.also { val off = bytes.take(i).sum(); it.position(off); it.limit(off + bytes[i]) }?.slice()
            if (i < 2) GLES30.glTexImage3D(tg, 0, ifmt, d[0], d[1], d[2], 0, GLES30.GL_RGBA, ty, data) else GLES30.glTexImage2D(tg, 0, ifmt, d[0], d[1], 0, GLES30.GL_RGBA, ty, data)
            GLES30.glTexParameteri(tg, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR); GLES30.glTexParameteri(tg, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            listOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_TEXTURE_WRAP_R).forEach { GLES30.glTexParameteri(tg, it, GLES30.GL_REPEAT) }
        }
        if (cached != null) { Log.i(TAG, "noise from cache in %.0f ms".format(ms(t0))) } else {
            val p = program(src, "GEN"); GLES30.glUseProgram(p)
            val fb = IntArray(1); GLES30.glGenFramebuffers(1, fb, 0); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fb[0])
            val out = ByteBuffer.allocateDirect(bytes.sum()).order(ByteOrder.nativeOrder())
            val layer = ByteBuffer.allocateDirect(512 * 512 * 16).order(ByteOrder.nativeOrder())   // one layer, read back as floats
            dims.forEachIndexed { i, d ->
                GLES30.glViewport(0, 0, d[0], d[1]); u1(p, "uN", d[0].toFloat()); u1i(p, "uMode", i)
                for (z in 0 until d[2]) {
                    if (i < 2) GLES30.glFramebufferTextureLayer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, tex[i], 0, z)
                    else GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[i], 0)
                    u1(p, "uZ", z.toFloat()); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
                    // ES 3.0 reads a float target back as RGBA/FLOAT; the GPU wrote half floats, so the conversion back is exact
                    layer.clear(); GLES30.glReadPixels(0, 0, d[0], d[1], GLES30.GL_RGBA, if (halfFloat) GLES30.GL_FLOAT else GLES30.GL_UNSIGNED_BYTE, layer)
                    val n = d[0] * d[1] * 4
                    if (halfFloat) { val fl = layer.asFloatBuffer(); for (k in 0 until n) out.putShort(android.util.Half.toHalf(fl.get(k))) }
                    else { layer.limit(n); out.put(layer) }
                }
            }
            val err = GLES30.glGetError()
            if (err == GLES30.GL_NO_ERROR) try {
                out.flip(); val tmp = File(file.path + ".tmp")
                java.io.FileOutputStream(tmp).channel.use { ch -> while (out.hasRemaining()) ch.write(out) }
                if (!tmp.renameTo(file)) tmp.delete()
            } catch (e: Exception) { Log.w(TAG, "noise not cached", e) }
            Log.i(TAG, "noise generated in %.0f ms (cached: %s)".format(ms(t0), err == GLES30.GL_NO_ERROR))
        }
        // the maples' branching: unit 15
        val tt = IntArray(1); GLES30.glGenTextures(1, tt, 0); GLES30.glActiveTexture(GLES30.GL_TEXTURE15); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tt[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA32F, SceneParams.SEG_MAX * 2, 2, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, direct(SceneParams.treeTexture))
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST); GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
    }

    /** One jittered frame into the four slices, blended into the running average (clouds still: the same uT for all 24). */
    private var k = 0
    private var sceneT = 40f
    /**
     * The next band of a live sky's frame k (PF8); true when it completes the frame. A whole frame is ~440 ms of GPU on the S21, and
     * the page's own frames wait behind whatever is queued: sent whole, 24 of them froze the page for ~10 s. Each band waits for the
     * GPU, then leaves it free for [LIVE_GAP] ms. The band height is kept per slice: a cloud row costs far more than a land row.
     */
    private fun accumulate(): Boolean {
        if (prm == null) return false
        if (bandI == 0 && bandY == 0) frameUniforms()
        if (fence != 0L) { GLES30.glClientWaitSync(fence, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 100_000_000L); GLES30.glDeleteSync(fence); fence = 0L }   // not the last page frame's time
        val i = bandI; val sh = slices[i].h; val hh = minOf(bandH[i], sh - bandY); val t = now()
        drawSlice(i, bandY, bandY + hh)
        val f = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0); GLES30.glClientWaitSync(f, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 2_000_000_000L); GLES30.glDeleteSync(f)
        bandH[i] = nextBand(bandH[i], hh, ms(t), LIVE_BAND)
        bandY += hh
        if (bandY >= sh) { bandY = 0; bandI++ }
        if (bandI < 4) { Thread.sleep(LIVE_GAP); return false }
        bandI = 0; k++; mipDirty = true; return true
    }
    private var bandI = 0; private var bandY = 0
    private val bandH = IntArray(4) { 32 }
    /** A live sky from its first frame, on screen as it sharpens: only when there is no finished sky to show (PF9). */
    private fun restart() { dropBack(); k = 0; bandI = 0; bandY = 0; converged = false; driftT0 = 0L }

    // PF9: a live sky is drawn out of sight, into slices of its own, while a finished sky stays on screen (the one showing, or at
    // open a baked stand-in for this hour); complete, it takes its place with the X1 fade. ~135 MB of textures while it lasts.
    private var back: List<Tgt>? = null; private var backPrm: SceneParams.Out? = null
    /** Starts [next] out of sight; false when the GPU has no room for it. */
    private fun build(next: SceneParams.Out): Boolean {
        if (back == null) back = try { while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit
            newSlices().also { check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "no room" } } } catch (e: IllegalStateException) { Log.w(TAG, "no second set of slices", e); return false }
        backPrm = next; k = 0; bandI = 0; bandY = 0; return true
    }
    private fun dropBack() { back?.forEach { free(it) }; back = null; backPrm = null }
    private fun free(x: Tgt) { GLES30.glDeleteFramebuffers(1, intArrayOf(x.f), 0); GLES30.glDeleteTextures(2, intArrayOf(x.t, x.m), 0) }
    /** The sky drawn out of sight is complete: it takes the screen, the old one fading out over it. */
    private fun swap() {
        snapshot(); val was = slices; slices = back!!; prm = backPrm; back = null; backPrm = null; was.forEach { free(it) }
        mipDirty = true; driftT0 = now(); sampleWanted = true; trn?.t0 = now(); Log.i(TAG, "converged out of sight: fading in")
    }
    private fun newSlices() = (0..3).map { target(W + 2 * margin + if (it == 1) E else 0, H + 2 * margin, if (it >= 2) "mat" else "pad", mips = it != 1) }
    /** Frame k's scene uniforms in both programs (the jitter differs per frame; the clouds hold still: the same uT for all 24). */
    private fun frameUniforms() {
        val o = backPrm ?: prm ?: return
        val off = if (k == 0) floatArrayOf(0f, 0f) else floatArrayOf(Math.random().toFloat() - .5f, Math.random().toFloat() - .5f)
        listOf(pSky, pLand).forEach { p ->
            apply(p, o.scene, o.ints)
            u2(p, "uRes", W.toFloat(), H.toFloat()); u2(p, "uMargin", margin.toFloat(), margin.toFloat()); u1(p, "uSplit", 30f)
            u2(p, "uOff", off[0], off[1]); u1(p, "uFrame", (k % 97).toFloat()); u1(p, "uT", sceneT)
        }
    }
    /** Rows y0 until y1 of slice i, blended into the running average at frame k. */
    private fun drawSlice(i: Int, y0: Int, y1: Int) {
        val x = (back ?: slices)[i]; val p = if (i < 2) pSky else pLand
        if (k == 0) GLES30.glDisable(GLES30.GL_BLEND) else { GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendColor(0f, 0f, 0f, 1f / (k + 1)); GLES30.glBlendFunc(GLES30.GL_CONSTANT_ALPHA, GLES30.GL_ONE_MINUS_CONSTANT_ALPHA) }
        GLES30.glUseProgram(p); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, x.f); GLES30.glViewport(0, 0, x.w, x.h); u1(p, "uSlice", i.toFloat())
        val part = y0 > 0 || y1 < x.h
        if (part) { GLES30.glEnable(GLES30.GL_SCISSOR_TEST); GLES30.glScissor(0, y0, x.w, y1 - y0) }
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        if (part) GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private var vpW = W; private var vpH = H
    private fun pass(p: Int, dst: Tgt?, src: Tgt, set: () -> Unit) {
        GLES30.glUseProgram(p); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst?.f ?: 0); GLES30.glViewport(0, 0, dst?.w ?: vpW, dst?.h ?: vpH)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.t); u1i(p, "uSrc", 3)
        set(); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }
    private fun blur(src: Tgt, tmp: Tgt, dst: Tgt, k: Float = 1f) {
        pass(pBl, tmp, src) { u2(pBl, "uDst", tmp.w.toFloat(), tmp.h.toFloat()); u2(pBl, "uDir", k / src.w, 0f) }
        pass(pBl, dst, tmp) { u2(pBl, "uDst", dst.w.toFloat(), dst.h.toFloat()); u2(pBl, "uDir", 0f, k / tmp.h) }
    }

    private var mipDirty = true
    private fun mips() {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE6)
        listOf(slices[0].t, slices[2].t, slices[3].t, slices[2].m, slices[3].m).forEach { t ->
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t); GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR) }
        mipDirty = false
    }
    private fun compose(scroll: Float, band: Boolean) {
        val o = prm ?: return
        // RP2: a scroll-only frame re-composites only the rows the scroll changes (BAND_TOP..BAND_BOT); the rest of acc keeps the
        // last full frame, which is what a full compose would draw there (apart from the live layer, refreshed by the next full frame)
        if (band) bandScissor()
        apply(pC, o.compose)
        val drift = driftPx()
        slices.forEachIndexed { i, x -> GLES30.glActiveTexture(GLES30.GL_TEXTURE7 + i); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, x.t); u1i(pC, "uS$i", 7 + i); u2(pC, "uO$i", tiltX * Tilt.AMP[i] * dpr + if (i == 1) drift else 0f, tiltY * Tilt.AMP[i] * .6f * dpr) }
        listOf(2, 3).forEachIndexed { j, i -> GLES30.glActiveTexture(GLES30.GL_TEXTURE11 + j); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, slices[i].m); u1i(pC, "uM$i", 11 + j) }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, acc.f); GLES30.glViewport(0, 0, W, H)
        u2(pC, "uRes", W.toFloat(), H.toFloat()); u2(pC, "uMargin", margin.toFloat(), margin.toFloat())
        u2(pC, "uSliceRes", (W + 2 * margin).toFloat(), (H + 2 * margin).toFloat()); u2(pC, "uSliceRes1", (W + 2 * margin + E).toFloat(), (H + 2 * margin).toFloat())
        GLES30.glUniform4f(loc(pC, "uXf"), 1f, 1f, 0f, 0f); u1(pC, "uT", if (live) 40f + secs() else 40f)
        // SC1: the scroll is the renderer's own (it moves faster than the sky is set)
        val sc = maxOf(0f, scroll); val kS = minOf(1f, sc / 200f)
        if (kS > 0f && mipDirty) mips()
        u1(pC, "uScrK", kS); u1(pC, "uLift", .15f * minOf(sc, 200f) * dpr)
        skyT = 1f - (1f - kS) * (1f - kS)
        if (!live) u1(pC, "uBirds", 0f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        if (band) GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }
    /** Frame px the near clouds have slid into their room since shown: 0.8 CSS px/s, easing to a stop as the room runs out (~70 s). */
    private var driftT0 = 0L
    private fun driftPx(): Float {
        if (!live || driftT0 == 0L) return 0f
        val d = ms(driftT0) / 1000.0 * .8 * dpr; val k0 = .8 * E
        return (if (d < k0) d else k0 + .2 * E * (1 - Math.exp(-(d - k0) / (.2 * E)))).toFloat()
    }
    /** Limits drawing to the scroll band's rows (RP2). */
    private fun bandScissor() { GLES30.glEnable(GLES30.GL_SCISSOR_TEST); val y0 = (H * (1f - BAND_BOT)).toInt(); GLES30.glScissor(0, y0, W, Math.ceil(H * (1.0 - BAND_TOP)).toInt() - y0) }
    private fun post(band: Boolean = false) {
        val o = prm ?: return
        // PF6: the bloom's sources (sun, moon, lit cloud) are sky, which a scroll does not move; a band frame keeps the last full
        // frame's bloom (~5 ms of GPU on the S21), redrawn by the next full frame
        if (!band) {
            pass(pB, a, acc) { u2(pB, "uDst", a.w.toFloat(), a.h.toFloat()); u2(pB, "uSrcTexel", 1.5f / acc.w, 1.5f / acc.h); u1(pB, "uTh", .72f) }
            blur(a, b, a)
            pass(pB, c, a) { u2(pB, "uDst", c.w.toFloat(), c.h.toFloat()); u2(pB, "uSrcTexel", 1.5f / a.w, 1.5f / a.h); u1(pB, "uTh", -10f) }
            blur(c, d, c)
        }
        // PF1: the shafts come from the sun or moon above the band; a band frame keeps the last full frame's (9 ms of GPU on the S21)
        if (o.raysOn && !band) { pass(pR, r, acc) { apply(pR, o.rays); u2(pR, "uDst", r.w.toFloat(), r.h.toFloat()); u2(pR, "uRes", W.toFloat(), H.toFloat()) }; blur(r, b, r) }
        apply(pF, o.final)
        // PF1: a band frame grades only the band's rows at full size (the rest of fin keeps the last full frame; bloom spilling past
        // the band is redrawn by the next full frame, at most 33 ms later)
        if (band) bandScissor()
        pass(pF, fin, acc) {
            u1i(pF, "uScene", 3)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE4); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, a.t); u1i(pF, "uB1", 4)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE5); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, c.t); u1i(pF, "uB2", 5)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE6); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, r.t); u1i(pF, "uR", 6)
            u2(pF, "uRes", W.toFloat(), H.toFloat()); u1(pF, "uT", secs() % 100f)
        }
        if (band) GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }
    /**
     * The blur pyramid, from the finished frame: g2, g4, g8 plain downsamples; while the page is scrolled also sb4 (the frame
     * blurred [SKY_BLUR1] CSS px, at 1/4) and g16 (blurred [SKY_BLUR2], at 1/16) for the sky's scroll blur (SG1).
     */
    private fun pyramid(skyBlur: Boolean) {
        val down = { src: Tgt, dst: Tgt -> pass(pB, dst, src) { u2(pB, "uDst", dst.w.toFloat(), dst.h.toFloat()); u2(pB, "uSrcTexel", .5f / src.w, .5f / src.h); u1(pB, "uTh", -10f) } }
        down(fin, g2); down(g2, g4); down(g4, g8)
        if (skyBlur) {
            // sigma in the level's px; the 9-tap blur is sigma ~1.64 per pass at k 1, so k = sigma / (1.64 sqrt(passes))
            val k1 = (SKY_BLUR1 * dpr / 4f) / (1.64f * Math.sqrt(2.0).toFloat())
            blur(g4, sb4t, sb4, k1); blur(sb4, sb4t, sb4, k1)
            down(g8, g16)
            val k2 = (SKY_BLUR2 * dpr / 16f) / (1.64f * 2f)
            repeat(4) { blur(g16, g16b, g16, k2) }
        }
    }
    /** The glass's backdrop: g8 blurred to CSS blur(29px) at this dpr, toward the sky's own scroll blur as the page scrolls (a card
     *  is never sharper than the sky beside it), saturated as the glass mode asks (1.6 day, 1 night). */
    private fun glass(skyT: Float) {
        val kk = (com.jcwear.coach.domain.sky.GlassRule.GLASS_BLUR.toFloat() * dpr / 8f) / (1.64f * Math.sqrt(2.0).toFloat())   // GlassRule.GLASS_BLUR CSS px as sigma at 1/8 (the rule measures the same blur)
        blur(g8, g8b, g8, kk); blur(g8, g8b, g8, kk)
        EGL14.eglMakeCurrent(dpy, glassSurf, glassSurf, eglCtx); vpW = GW; vpH = GH
        pass(pG, null, g8) { u2(pG, "uDst", GW.toFloat(), GH.toFloat()); u1(pG, "uSat", glassSat)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE4); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, g16.t); u1i(pG, "uB2", 4)
            u1(pG, "uMix", if (skyT > SKY_SPLIT) (skyT - SKY_SPLIT) / (1f - SKY_SPLIT) else 0f) }
        EGL14.eglSwapBuffers(dpy, glassSurf)
        vpW = W; vpH = H
    }
    /** SG1: how far the sky is blurred, 0..1 (eased over the first 200 CSS px of scroll, as SC1's land). */
    private var skyT = 0f
    private fun present(withGlass: Boolean) {
        if (!::sceneSurf.isInitialized) return   // warm (PF2): no surface yet; the frame drawn when it arrives shows the sky
        val t = skyT
        if (withGlass || t > 0f) pyramid(t > 0f)
        EGL14.eglMakeCurrent(dpy, sceneSurf, sceneSurf, eglCtx)
        if (t > 0f) {
            pass(pSB, null, fin) { u2(pSB, "uDst", W.toFloat(), H.toFloat()); u1(pSB, "uT", t); u1(pSB, "uSplit", SKY_SPLIT)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE4); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sb4.t); u1i(pSB, "uB1", 4)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE5); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, g16.t); u1i(pSB, "uB2", 5) }
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fin.f); GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, 0)
            GLES30.glBlitFramebuffer(0, 0, W, H, 0, 0, W, H, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
        }
        EGL14.eglSwapBuffers(dpy, sceneSurf)
        if (withGlass && glassReader != null) glass(t)
        firstFrame.complete(Unit)
        EGL14.eglMakeCurrent(dpy, pbuf, pbuf, eglCtx)
    }

    // ---------------------------------------------------------------- transitions (X1)
    private class Trn(val dur: Double) { var t0 = 0L; var made = 0L; var n = 0 }
    private var trn: Trn? = null
    /** The picture on screen, kept to fade from. */
    private fun snapshot() {
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fin.f); GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, old.f)
        GLES30.glBlitFramebuffer(0, 0, W, H, 0, 0, W, H, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
        trn = Trn(if (reduceMotion) 1200.0 else 1800.0).also { it.made = now() }
    }
    /** The old picture over the new: all of it until the new sky is complete, then fading out (eased). */
    private fun xfade(tr: Trn) {
        val t = if (tr.t0 == 0L) 0.0 else minOf(1.0, ms(tr.t0) / tr.dur); val p = (t * t * (3 - 2 * t)).toFloat()
        pass(pX, fin, old) { u2(pX, "uDst", W.toFloat(), H.toFloat()); u1(pX, "uP", p); u1(pX, "uStyle", 1f)
            GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFuncSeparate(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ZERO, GLES30.GL_ONE) }
        GLES30.glDisable(GLES30.GL_BLEND); tr.n++
        if (t >= 1) { trn = null; Log.i(TAG, "fade: held %.0f ms, faded %.0f ms over %d frames".format((tr.t0 - tr.made) / 1e6, ms(tr.t0), tr.n)) }
    }

    // ---------------------------------------------------------------- the loop
    private var fence = 0L
    private var tiltX = 0f; private var tiltY = 0f; private var tiltT = 0L
    private fun frame(scroll: Float, withGlass: Boolean, band: Boolean = false) {
        // one frame in flight: the UI's own GPU work never queues behind several of ours (SP1)
        if (fence != 0L) { GLES30.glClientWaitSync(fence, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 100_000_000L); GLES30.glDeleteSync(fence); fence = 0L }
        // the tilt moves on full frames only: a scroll band drawn at another tilt than the rows around it would show a seam
        if (!band) { val t = now(); tilt.step(if (tiltT == 0L) 0.0 else (t - tiltT) / 1e9); tiltT = t; tiltX = tilt.x.toFloat(); tiltY = tilt.y.toFloat()
            tiltMax[0] = maxOf(tiltMax[0], Math.abs(tiltX)); tiltMax[1] = maxOf(tiltMax[1], Math.abs(tiltY)) }
        compose(scroll, band); post(band); val tr = trn; if (tr != null) xfade(tr)
        present(withGlass || tr != null)
        fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0); GLES30.glFlush()
        frames[if (band) 1 else 0]++
    }
    /** Frames drawn since start: [full, band-only] (logged on pause, for the RP2 measurement). */
    private val frames = IntArray(2)

    /**
     * Scroll frames (RP2). 1: clamped at 200 px, band-only between the live layer's 30 fps frames (adopted). 0: every scroll change
     * in full, as RP1, for A/B in debug builds: `adb shell setprop debug.sky.scroll 0` (read every 2 s, so it can change while the
     * page is open). A 30 fps cap while scrolling was measured too and dropped (RP2: 25-32% janky; the page itself drew fewer frames).
     */
    private var mode = 1
    private fun prop(n: String) = try { Runtime.getRuntime().exec(arrayOf("getprop", n)).inputStream.bufferedReader().readText().trim() } catch (_: Exception) { "" }

    private fun loop() {
        var gen = -1; var lastScroll = Float.NaN; var last = 0L
        val debuggable = (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0; var propAt = 0L
        while (running) {
            if (debuggable && ms(propAt) > 2000) {   // debug A/B: the mode can change while the page is open
                propAt = now(); val m = if (prop("debug.sky.scroll") == "0") 0 else 1
                if (m != mode || frames.sum() == 0) { mode = m; Log.i(TAG, "scroll frames: mode $mode") }
                if (frames.sum() == 0 && prop("debug.sky.live") == "0") { live = false; Log.i(TAG, "live layer off (debug)") }   // RP2's seam check
            }
            newOut?.let { o -> newOut = null
                EGL14.eglMakeCurrent(dpy, pbuf, pbuf, eglCtx)
                if (::sceneSurf.isInitialized) EGL14.eglDestroySurface(dpy, sceneSurf)
                sceneSurf = EGL14.eglCreateWindowSurface(dpy, cfg, o, intArrayOf(EGL14.EGL_NONE), 0)
                if (!::glassSurf.isInitialized) glassReader?.let { glassSurf = EGL14.eglCreateWindowSurface(dpy, cfg, it.surface, intArrayOf(EGL14.EGL_NONE), 0) }
                glassDirty = true; Log.i(TAG, "new surface") }   // glassDirty: draw a frame into it at once
            if (paused) { idle(); continue }
            val g = inputGen
            if (g != gen) {   // a new sky or hour: baked when the two keyframes around the hour are, else live
                val i = input
                if (i == null) { idle(); continue }
                gen = g; val fade = inputFade && converged; sampleWanted = true
                val next = SceneParams.build(i.copy(dpr = dpr.toDouble(), w = W, h = H, live = live, scroll = 0.0))
                val day = inputDay; val setId = day?.id ?: i.sky.toString()
                val dir = SkyBakes.dir(ctx, SkyBakes.key(ctx, setId, i.seed, W, H)); val (a, b, w) = SceneParams.bracket(i.hour)
                // baked when both keyframes are, and (BL1) the hour's sky is the baked one: an afternoon ahead of pace builds
                // cumulus the bakes do not have, so it renders live
                if (halfFloat && SkyBakes.has(dir, a) && SkyBakes.has(dir, b) && day?.bakeable(i.hour) != false) {
                    if (fade) snapshot()
                    dropBack(); prm = next; want = Want(dir, a, b, w.toFloat()); playingBaked = true; liveIn = null; liveSet = null
                } else {
                    // the same sky within ten minutes of the hour converged: keep it (a live re-render is ~8 s of full GPU)
                    // (BL1: a body sky changes a little every minute, fog and cloud building, so the same day counts as the same sky)
                    val keep = !playingBaked && liveIn?.let { (it.sky == i.sky || (day != null && liveSet == day.id)) && it.seed == i.seed && Math.abs(it.hour - i.hour) < 1.0 / 6 } == true
                    if (!keep) {
                        want = null; sceneT = 40f; liveIn = i; liveSet = day?.id; playingBaked = false
                        val s = if (converged || !halfFloat) null else SkyBakes.standIn(ctx, W, H, i.hour)
                        if ((converged || s != null) && build(next)) {
                            if (s != null) { Log.i(TAG, "stand-in: ${s.dir.name}"); want = Want(s.dir, a, b, w.toFloat())
                                prm = SceneParams.build(i.copy(sky = com.jcwear.coach.domain.sky.DaySky(s.body).bakeSky(i.hour), seed = s.day, dpr = dpr.toDouble(), w = W, h = H, live = live, scroll = 0.0)) }
                        } else { if (fade) snapshot(); prm = next; restart() }
                        Log.i(TAG, "live: ${if (day?.bakeable(i.hour) == false) "activity builds cloud" else "no bake"} at ${i.hour} (${dir.name})") }
                }
            }
            // SC1's lift, blur and fade are complete at 200 CSS px: past it a scroll changes nothing the renderer draws (RP2)
            val sc = if (mode > 0) scrollCss.coerceIn(0f, 200f) else scrollCss; val moved = sc != lastScroll
            val wb = want
            if (wb != null) {
                if (bakedStep(wb)) { frame(sc, withGlass = true); lastScroll = sc; last = now(); maybeSample(sc); continue }
                if (!converged) { Thread.sleep(4); continue }                // loading, and nothing on screen yet
            }
            val busy = SystemClock.uptimeMillis() - touchedAt < TOUCH_HOLD
            val building = wb == null && backPrm != null && !busy && trn == null
            if (building) { if (k < 24) accumulate() else swap() }
            else if (wb == null && backPrm == null && k < 24 && !(busy && (k > 0 || trn != null))) {
                // PF8: while the page is touched or scrolling the sky on screen holds at the frames it has, drawn as a finished one below
                if (!accumulate()) continue
                frame(sc, withGlass = true); lastScroll = sc; last = now()
                if (k == 2) maybeSample(sc, early = true)
                if (k == 24) { converged = true; driftT0 = now(); trn?.let { if (it.t0 == 0L) it.t0 = now() }; Log.i(TAG, "converged"); maybeSample(sc) }
                continue
            }
            val fading = trn?.let { it.t0 != 0L } == true                    // a fade runs at the display's rate
            val due = (live && ms(last) >= 1000.0 / 30) || fading
            val glassNow = glassDirty; glassDirty = false
            if (!moved && !due && !glassNow) { maybeSample(sc); if (building) Unit else if (live) Thread.sleep(2) else idle(); continue }
            // at rest the cards sit on the flat page (T8): their backdrop only changes while the page scrolls. A scroll between the
            // live layer's full frames re-composites the scroll band only (RP2); `last` times the full frames
            val band = mode == 1 && !due
            frame(sc, withGlass = moved || glassNow, band = band); lastScroll = sc; if (!band) last = now()
            if (!band) maybeSample(sc)
        }
    }
    private fun idle() = synchronized(wake) { wake.wait(250) }

    // ---------------------------------------------------------------- bakes: play (RP3)
    private class Want(val dir: File, val a: Double, val b: Double, val w: Float)
    private var want: Want? = null
    private var liveIn: SceneParams.Input? = null; private var liveSet: String? = null
    private val loader = Executors.newSingleThreadExecutor()
    /** Keyframes on the GPU: set/hour -> 8 textures (colour and aux per slice), at most the two in use. */
    private val resident = HashMap<String, IntArray>()
    private var pending: Future<Map<String, List<SkyBakes.Image>>>? = null
    private fun rk(dir: File, hour: Double) = "${dir.name}/$hour"

    /** One step toward showing [wb]: start reading what is missing, upload what arrived, or decode. True when decoded (draw now). */
    private fun bakedStep(wb: Want): Boolean {
        val p = pending
        if (p != null) {
            if (!p.isDone) return false
            pending = null
            val got = try { p.get() } catch (e: Exception) {
                Log.e(TAG, "baked sky failed to load; live instead", e)
                want = null; playingBaked = false; liveIn = input; backPrm?.let { prm = it }; restart()
                return false
            }
            val t = now()
            for ((n, imgs) in got) resident[n] = IntArray(8) { j -> upload(imgs[j]) }
            Log.i(TAG, "baked: uploaded ${got.keys} in ${"%.0f".format(ms(t))} ms")
            return false
        }
        val need = listOf(wb.a, wb.b).distinct().filter { rk(wb.dir, it) !in resident }
        if (need.isNotEmpty()) { read(wb.dir, need); return false }
        val keepN = setOf(rk(wb.dir, wb.a), rk(wb.dir, wb.b))
        resident.keys.filter { it !in keepN }.forEach { n -> resident.remove(n)?.let { GLES30.glDeleteTextures(8, it, 0) } }
        decode(resident.getValue(rk(wb.dir, wb.a)), resident.getValue(rk(wb.dir, wb.b)), wb.w)
        want = null; if (backPrm == null) k = 24   // else a stand-in: today's sky is still to be drawn, out of sight
        if (!converged) Log.i(TAG, "baked: showing ${wb.a}-${wb.b} at ${"%.3f".format(wb.w)} (${wb.dir.name})")
        converged = true; if (driftT0 == 0L) driftT0 = now(); trn?.let { if (it.t0 == 0L) it.t0 = now() }
        return true
    }
    private fun read(dir: File, hours: List<Double>) {
        val t = now()
        pending = loader.submit<Map<String, List<SkyBakes.Image>>> {
            hours.associate { hr -> rk(dir, hr) to (0..3).flatMap { i -> listOf(SkyBakes.read(SkyBakes.file(dir, hr, i, false)), SkyBakes.read(SkyBakes.file(dir, hr, i, true))) } }
                .also { Log.i(TAG, "baked: read $hours in ${"%.0f".format(ms(t))} ms") }
        }
    }
    /** PF9: at app open, the likely sky's keyframes are read while the data loads; a wrong guess only costs the read. */
    private fun preload() {
        val t = java.time.LocalTime.now(); val hour = t.hour + t.minute / 60.0
        val s = SkyBakes.standIn(ctx, W, H, hour) ?: return; val (a, b, _) = SceneParams.bracket(hour)
        read(s.dir, listOf(a, b).distinct())
    }
    private fun upload(im: SkyBakes.Image): Int {
        val t = IntArray(1); GLES30.glGenTextures(1, t, 0); GLES30.glActiveTexture(GLES30.GL_TEXTURE6); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, im.w, im.h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, im.px)
        listOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER).forEach { GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, it, GLES30.GL_NEAREST) }
        listOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T).forEach { GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, it, GLES30.GL_CLAMP_TO_EDGE) }
        return t[0]
    }
    /** The hour between two baked keyframes: their slices blended in linear light into the live slices (colour, coverage, wind). */
    private fun decode(ta: IntArray, tb: IntArray, w: Float) {
        GLES30.glUseProgram(pD); GLES30.glDisable(GLES30.GL_BLEND)
        slices.forEachIndexed { i, x ->
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, x.f); GLES30.glViewport(0, 0, x.w, x.h)
            listOf(ta[2 * i] to "uAc", ta[2 * i + 1] to "uAa", tb[2 * i] to "uBc", tb[2 * i + 1] to "uBa").forEachIndexed { j, (t, n) ->
                GLES30.glActiveTexture(GLES30.GL_TEXTURE7 + j); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t); u1i(pD, n, 7 + j) }
            u1(pD, "uW", w); u2(pD, "uDst", x.w.toFloat(), x.h.toFloat()); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }
        mipDirty = true
    }

    // ---------------------------------------------------------------- bakes: make (RP3, offscreen)
    class KeyframeStat(val hour: Double, val ms: Double, val gpuMs: Double, val encodeMs: Double, val bytes: Long)
    /**
     * Offscreen only: bakes [hours] of [inp]'s day into [key]'s set (keyframes already there are skipped). Each converges over 24
     * frames in horizontal bands sized to take about [budgetMs] of GPU, with [gapMs] between bands so the rest of the phone keeps
     * the GPU most of the time (the prototype's renderSliced), then is encoded and written. Blocks the caller; [stop] is polled
     * between bands (false returned: stopped, the finished keyframes kept). [inp].doy is the day's start; the hour is added.
     */
    fun bake(key: SkyBakes.Key, inp: SceneParams.Input, hours: List<Double>, budgetMs: Double, gapMs: Long, stop: () -> Boolean,
             skyAt: (Double) -> com.jcwear.coach.domain.sky.SkyState = { inp.sky }, each: (KeyframeStat) -> Unit): Boolean {
        check(offscreen) { "bake needs an offscreen renderer" }
        val done = CountDownLatch(1); var ok = false; var err: Throwable? = null
        h.post {
            try { if (!::dpy.isInitialized) init(null); check(halfFloat) { "no half-float targets: bakes need them" }; ok = bakeOn(key, inp, hours, budgetMs, gapMs, stop, skyAt, each) }
            catch (t: Throwable) { err = t } finally { done.countDown() }
        }
        done.await(); err?.let { throw it }; return ok
    }
    private fun bakeOn(key: SkyBakes.Key, inp: SceneParams.Input, hours: List<Double>, budgetMs: Double, gapMs: Long, stop: () -> Boolean,
                       skyAt: (Double) -> com.jcwear.coach.domain.sky.SkyState, each: (KeyframeStat) -> Unit): Boolean {
        val dir = SkyBakes.dir(ctx, key); dir.mkdirs()
        val pE = program(asset("ENCODE.glsl"), "ENCODE")
        val outs = HashMap<Int, Tgt>(); val px = ByteBuffer.allocateDirect(slices.maxOf { it.w * it.h * 4 }).order(ByteOrder.nativeOrder())
        var bh = 32
        for (hr in hours) {
            if (SkyBakes.has(dir, hr)) continue
            val t = now(); var gpu = 0.0
            prm = SceneParams.build(inp.copy(sky = skyAt(hr), hour = hr, doy = inp.doy + hr / 24, dpr = dpr.toDouble(), w = W, h = H, live = false, bake = true, scroll = 0.0))
            sceneT = 40f; k = 0
            while (k < 24) {
                frameUniforms()
                for (i in 0..3) {
                    var y = 0; val sh = slices[i].h
                    while (y < sh) {
                        if (stop()) return false
                        val hh = minOf(bh, sh - y); val tb = now()
                        drawSlice(i, y, y + hh)
                        val f = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0); GLES30.glClientWaitSync(f, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 2_000_000_000L); GLES30.glDeleteSync(f)
                        val dt = ms(tb); gpu += dt
                        bh = maxOf(4, minOf(sh, Math.round(hh * budgetMs / maxOf(dt, .25)).toInt()))   // next band: as tall as fits the budget at this one's cost
                        y += hh; if (gapMs > 0) Thread.sleep(gapMs)
                    }
                }
                k++
            }
            val te = now(); var bytes = 0L
            for (i in 0..3) {
                val x = slices[i]; val o = outs.getOrPut(x.w) { target(x.w, x.h, null, "u8") }
                for (mode in 0..1) {
                    GLES30.glUseProgram(pE); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, o.f); GLES30.glViewport(0, 0, x.w, x.h)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE3); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, x.t); u1i(pE, "uC", 3)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE4); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, x.m); u1i(pE, "uM", 4)   // the sky slices' pad too, as the prototype's bake
                    u1(pE, "uMode", mode.toFloat()); u1(pE, "uHasM", 1f); u2(pE, "uDst", x.w.toFloat(), x.h.toFloat())
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
                    GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 4); px.position(0)
                    GLES30.glReadPixels(0, 0, x.w, x.h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
                    val f = SkyBakes.file(dir, hr, i, mode == 1); SkyBakes.write(f, x.w, x.h, px); bytes += f.length()
                }
            }
            val st = KeyframeStat(hr, ms(t), gpu, ms(te), bytes)
            SkyBakes.done(dir, hr, "%.1f s, GPU %.1f s, encode %.1f s, %d bytes".format(java.util.Locale.ROOT, st.ms / 1000, gpu / 1000, st.encodeMs / 1000, bytes))
            each(st)
        }
        return true
    }

    private fun release() {
        if (!::dpy.isInitialized) return
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (::sceneSurf.isInitialized) EGL14.eglDestroySurface(dpy, sceneSurf)
        if (::glassSurf.isInitialized) EGL14.eglDestroySurface(dpy, glassSurf)
        EGL14.eglDestroySurface(dpy, pbuf)
        EGL14.eglDestroyContext(dpy, eglCtx); EGL14.eglTerminate(dpy)
        glassReader?.close()
    }

    companion object {
        /** PF2: the renderer set up at app open ([prewarm]); the first sky page [take]s it when its frame matches. */
        private var warm: SkyRenderer? = null
        fun prewarm(ctx: Context, w: Int, h: Int, dpr: Float) = synchronized(Companion) { if (warm == null) warm = SkyRenderer(ctx, w, h, dpr).also { it.warm() } }
        fun take(w: Int, h: Int, dpr: Float): SkyRenderer? = synchronized(Companion) {
            val r = warm; warm = null
            if (r != null && (r.W != w || r.H != h || r.dpr != dpr)) { Log.i(TAG, "warm renderer ${r.W}x${r.H} unused (page ${w}x$h)"); r.stop(); null } else r
        }
        /** PF8: the page was touched or scrolled: a live sky still converging leaves it the GPU for [TOUCH_HOLD] ms. */
        fun touched() { touchedAt = SystemClock.uptimeMillis() }
        @Volatile private var touchedAt = 0L
        private const val TOUCH_HOLD = 500L
        private const val LIVE_BAND = 12.0; private const val LIVE_GAP = 4L   // ms of GPU per band, ms free after it
        private const val TAG = "SkyRenderer"
        /** Sky pages on screen now: a bake holds while any is (RP3: baking beside the visible sky left 12-31% of its frames janky). */
        @Volatile var visiblePages = 0; private set
        /**
         * The rows a scroll changes (screen fraction from the top), from COMPOSE.glsl's SC1 terms: below 0.60 nothing moves (band = 0);
         * above, the highest thing moved is the taller maple's crown (lip ~0.387 - height 0.108 = 0.279), lifted up to 30 CSS px
         * and reached by the blur's taps (~35 frame px at its top mip): 0.279 - (60 + 80)/1830 ~ 0.20; kept at 0.18 for a margin.
         */
        private const val BAND_TOP = .18f
        private const val BAND_BOT = .61f
        const val VERT = "#version 300 es\nin vec2 a; void main(){ gl_Position = vec4(a, 0., 1.); }"
        // CSS saturate(s) (Filter Effects feColorMatrix), on the sRGB values
        /** SG1: the sky's scroll blur: amount 0..1 goes sharp -> SKY_BLUR1 (to uSplit) -> SKY_BLUR2, dithered (8-bit levels upsampled band on OLED). */
        const val SKY_BLUR1 = 10f
        const val SKY_BLUR2 = 48f
        const val SKY_SPLIT = .35f
        const val SKYBLUR = """#version 300 es
precision highp float; uniform sampler2D uSrc, uB1, uB2; uniform vec2 uDst; uniform float uT, uSplit; out vec4 o;
float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x*p.y); }
void main(){ vec2 uv = gl_FragCoord.xy/uDst;
  vec3 a = texture(uSrc, uv).rgb, b = texture(uB1, uv).rgb, c = texture(uB2, uv).rgb;
  vec3 r = uT < uSplit ? mix(a, b, uT/uSplit) : mix(b, c, (uT - uSplit)/(1. - uSplit));
  o = vec4(r + (hash(gl_FragCoord.xy) - .5)/255.*step(uSplit*.5, uT), 1.); }"""
        const val GLASS = """#version 300 es
precision highp float; uniform sampler2D uSrc, uB2; uniform vec2 uDst; uniform float uSat, uMix; out vec4 o;
void main(){ vec2 uv = gl_FragCoord.xy/uDst; vec3 c = mix(texture(uSrc, uv).rgb, texture(uB2, uv).rgb, uMix); float s = uSat;
  mat3 m = mat3(.213 + .787*s, .213 - .213*s, .213 - .213*s,  .715 - .715*s, .715 + .285*s, .715 - .715*s,  .072 - .072*s, .072 - .072*s, .072 + .928*s);
  o = vec4(clamp(m*c, 0., 1.), 1.); }"""
    }
}

/** PF8: the next band's height, from [drawn] rows that took [ms]: about [budget] ms of GPU, at most double, never under 8 rows. A
 *  slice's last band is cut short ([drawn] < [height]) and says little about the cost: the height is kept. */
internal fun nextBand(height: Int, drawn: Int, ms: Double, budget: Double): Int =
    if (drawn < height) height else Math.round(drawn * budget / maxOf(ms, .25)).toInt().coerceIn(8, maxOf(8, height * 2))
