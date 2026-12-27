package com.jcwear.coach.ui.sky

import android.content.Context
import com.jcwear.coach.domain.sky.SceneParams
import com.jcwear.coach.domain.sky.SkyState
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * Baked skies on this phone (lock plan step 3, round RP3; the prototype's 3.12-3.14 bakes). A set is one day's whole sky (its
 * SkyState and the day's formation seed) at one frame size, from one version of the scene shaders: the four depth slices of
 * each keyframe hour ([SceneParams.KEYFRAMES]) as baked by [SkyRenderer.bake], colour as RGBM in sqrt space and an aux image
 * (coverage, wind material), the prototype's format. A keyframe is complete when its marker file is written.
 *
 * Files are raw RGBA rows (bottom-up, as read back), PNG's "up" filter, deflated: exact bytes (an Android Bitmap would
 * premultiply the RGBM alpha), and no image codec to trust.
 *
 * One day kept (lock plan, bakes), and the fullest other set until the day's own is complete (PF9): it stands in ([standIn]) on
 * screen while a sky without bakes is drawn. Starting a set deletes the rest.
 */
object SkyBakes {
    private const val FMT = 1

    /** [sky]: the set's sky identity, a [com.jcwear.coach.domain.sky.DaySky.id] (the day's baked sky at every keyframe, BL1). */
    data class Key(val sky: String, val day: Int, val w: Int, val h: Int, val shader: String) {
        val id: String get() = "$day-" + sha1("$sky|$w|$h|$shader|$FMT").take(12)
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    @Volatile private var shaderV: String? = null
    /** The scene shaders' version: a set from older shaders is never played (the prototype bumps SKY_CACHE for the same reason). */
    fun shader(ctx: Context): String = shaderV ?: sha1(listOf("SKY", "LAND", "ENCODE").joinToString("") {
        ctx.assets.open("sky/$it.glsl").bufferedReader().readText() }).take(12).also { shaderV = it }

    fun key(ctx: Context, sky: String, day: Int, w: Int, h: Int) = Key(sky, day, w, h, shader(ctx))
    private fun root(ctx: Context) = File(ctx.filesDir, "sky-bakes")
    fun dir(ctx: Context, k: Key) = File(root(ctx), k.id)
    private fun hourName(h: Double) = "%05.2f".format(java.util.Locale.ROOT, h)
    fun file(dir: File, hour: Double, slice: Int, aux: Boolean) = File(dir, "${hourName(hour)}-s$slice-${if (aux) 'a' else 'c'}.skb")
    private fun marker(dir: File, hour: Double) = File(dir, "${hourName(hour)}.ok")
    fun has(dir: File, hour: Double) = marker(dir, hour).exists()
    fun done(dir: File, hour: Double, note: String) = marker(dir, hour).writeText(note)
    /** The keyframe hours baked in this set. */
    fun hours(ctx: Context, k: Key): List<Double> = SceneParams.KEYFRAMES.filter { has(dir(ctx, k), it) }
    fun bytes(ctx: Context, k: Key): Long = dir(ctx, k).listFiles()?.sumOf { it.length() } ?: 0L

    /** Before baking [k] from [body]: drop earlier days' sets and the day's other sets (another sky, frame or shader), but for the stand-in. */
    fun prune(ctx: Context, k: Key, today: Int, body: com.jcwear.coach.domain.sky.BodyInputs) {
        prune(root(ctx), k, today)
        dir(ctx, k).mkdirs()
        File(dir(ctx, k), LOOK).writeText("${k.w} ${k.h} $FMT\n${com.jcwear.coach.domain.sky.DaySky.encode(body)}")
        File(dir(ctx, k), "set.txt").writeText("${k.sky.replace("|", "\n")}\nday ${k.day}, frame ${k.w}x${k.h}, shader ${k.shader}, format $FMT\n")
    }

    internal fun prune(root: File, k: Key, today: Int) {
        val count = { d: File -> SceneParams.KEYFRAMES.count { has(d, it) } }
        val all = root.listFiles()?.toList() ?: return
        val spare = if (count(File(root, k.id)) == SceneParams.KEYFRAMES.size) null
            else all.filter { it.name != k.id && look(it, k.w, k.h) != null }.maxWithOrNull(compareBy({ count(it) }, { it.lastModified() }))
        all.forEach { d ->
            val day = d.name.substringBefore('-').toIntOrNull()
            if (d != spare && (day == null || day < today || (day == k.day && d.name != k.id))) d.deleteRecursively()
        }
    }
    private const val LOOK = "look.txt"
    /** A finished sky to show while another is drawn: a set, its formation's [day] and the [body] it was baked from. */
    class StandIn(val dir: File, val day: Int, val body: com.jcwear.coach.domain.sky.BodyInputs)
    private fun look(d: File, w: Int, h: Int): StandIn? {
        val f = File(d, LOOK); if (!f.exists()) return null
        val (frame, body) = f.readText().split('\n').takeIf { it.size == 2 } ?: return null
        if (frame != "$w $h $FMT") return null
        return StandIn(d, d.name.substringBefore('-').toIntOrNull() ?: return null, com.jcwear.coach.domain.sky.DaySky.decode(body) ?: return null)
    }
    /** The newest set that can show [hour] at this frame, whatever its day, body or shaders: the light is the hour's own. */
    fun standIn(ctx: Context, w: Int, h: Int, hour: Double) = standIn(root(ctx), w, h, hour)
    internal fun standIn(root: File, w: Int, h: Int, hour: Double): StandIn? {
        val (a, b, _) = SceneParams.bracket(hour)
        return root.listFiles()?.filter { has(it, a) && has(it, b) }?.sortedByDescending { it.lastModified() }?.firstNotNullOfOrNull { look(it, w, h) }
    }

    // ---------------------------------------------------------------- the last sky shown, for the nightly bake
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("sky_bakes", Context.MODE_PRIVATE)
    /** What the bakes need from the screen besides the body ([settle]): the frame it is drawn at. */
    fun remember(ctx: Context, w: Int, h: Int, day: Int) = prefs(ctx).edit().putInt("w", w).putInt("h", h).putInt("openDay", day).apply()
    /** Whether a sky page was shown on [day]. */
    fun openedOn(ctx: Context, day: Int) = prefs(ctx).getInt("openDay", -1) == day
    /**
     * The body today's sky is drawn from (BL1): the one first shown today, kept while later syncs only nudge it
     * ([com.jcwear.coach.domain.sky.DaySky.material]); [body] replaces it on a material change or a new day. Remembered for the bakes.
     */
    fun settle(ctx: Context, body: com.jcwear.coach.domain.sky.BodyInputs, day: Int): com.jcwear.coach.domain.sky.BodyInputs {
        val p = prefs(ctx)
        val prev = if (p.getInt("bodyDay", -1) == day) p.getString("body", null)?.let(com.jcwear.coach.domain.sky.DaySky::decode) else null
        // kept, with today's activity (the live layer: cumulus building ahead of pace)
        if (prev != null && !com.jcwear.coach.domain.sky.DaySky.material(prev, body))
            return prev.copy(steps = body.steps, stepsUsual = body.stepsUsual, stepsCurve = body.stepsCurve, strain = body.strain, strainUsual = body.strainUsual)
        p.edit().putString("body", com.jcwear.coach.domain.sky.DaySky.encode(body)).putInt("bodyDay", day).apply()
        return body
    }
    /** The last body shown (RP3's sets remembered a readiness only: read as that body). */
    fun lastBody(ctx: Context): com.jcwear.coach.domain.sky.BodyInputs? = prefs(ctx).let { p ->
        p.getString("body", null)?.let(com.jcwear.coach.domain.sky.DaySky::decode)
            ?: p.getInt("readiness", -1).takeIf { it >= 0 }?.let { com.jcwear.coach.domain.sky.BodyInputs(readiness = it.toDouble()) } }
    fun lastFrame(ctx: Context): Pair<Int, Int>? = prefs(ctx).let { p -> if (p.contains("w")) p.getInt("w", 824) to p.getInt("h", 1830) else null }

    // ---------------------------------------------------------------- the image files
    fun write(f: File, w: Int, h: Int, px: ByteBuffer) {
        val row = w * 4; val a = ByteArray(row * h); px.position(0); px.get(a)
        for (i in a.size - 1 downTo row) a[i] = (a[i] - a[i - row]).toByte()      // "up" filter, from the bottom so each row still sees its original neighbour
        val tmp = File("${f.path}.${System.nanoTime()}.tmp")   // a replaced bake may still be writing the same image
        DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { o ->
            o.writeInt(0x534B4231); o.writeInt(w); o.writeInt(h)                   // "SKB1"
            DeflaterOutputStream(o, Deflater(6), 1 shl 16).use { it.write(a) }
        }
        check(tmp.renameTo(f)) { "rename ${f.name}" }
    }
    class Image(val w: Int, val h: Int, val px: ByteBuffer)
    fun read(f: File): Image {
        DataInputStream(f.inputStream().buffered(1 shl 16)).use { i ->
            check(i.readInt() == 0x534B4231) { "${f.name}: not a sky bake" }
            val w = i.readInt(); val h = i.readInt(); val row = w * 4; val a = ByteArray(row * h)
            DataInputStream(InflaterInputStream(i, java.util.zip.Inflater(), 1 shl 16)).readFully(a)
            for (j in row until a.size) a[j] = (a[j] + a[j - row]).toByte()
            val bb = ByteBuffer.allocateDirect(a.size).order(ByteOrder.nativeOrder()); bb.put(a); bb.position(0)
            return Image(w, h, bb)
        }
    }
}
