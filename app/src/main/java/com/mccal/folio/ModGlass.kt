package com.mccal.folio

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

internal object ModGlassMode {
    private const val PREFS_NAME = "folio_liquid_glass"
    private const val KEY_USER_SET = "lite_user_set"
    private const val KEY_ENABLED = "lite_enabled"

    var liteOverride by mutableStateOf<Boolean?>(null)
        private set

    @Volatile private var initialized = false
    @Volatile private var cachedLowRam: Boolean? = null

    fun watch(context: Context) {
        ModPower.watch(context)
        if (initialized) return
        initialized = true
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_USER_SET, false)) {
                liteOverride = prefs.getBoolean(KEY_ENABLED, false)
            }
        }
        isLowRamDevice(context)
    }

    fun isLowRamDevice(context: Context): Boolean {
        cachedLowRam?.let { return it }
        val am = context.applicationContext.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val low = (am?.isLowRamDevice == true) ||
            (memInfo.totalMem > 0L && memInfo.totalMem <= FolioLiquid.LOW_RAM_BYTES_THRESHOLD)
        cachedLowRam = low
        return low
    }

    fun effectiveLite(context: Context): Boolean =
        ModPower.saving || (liteOverride ?: isLowRamDevice(context))

    fun setLite(context: Context, enabled: Boolean) {
        initialized = true
        liteOverride = enabled
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_USER_SET, true)
                .putBoolean(KEY_ENABLED, enabled)
                .apply()
        }
    }
}

@Composable
internal fun rememberLiteGlassMode(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(context) { ModGlassMode.watch(context) }
    return LocalSolidGlass.current || LocalLiteGlass.current || ModGlassMode.effectiveLite(context)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object AgslLiquidGlass {
    private val shaderSource = """
        uniform shader content;
        uniform float2 iResolution;
        uniform float iCorner;
        uniform float iStrength;
        uniform float iChromatic;
        uniform float iRefractBand;

        float sdRoundedBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r);
            return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(iResolution, float2(1.0));
            float2 halfSize = res * 0.5;
            float r = clamp(iCorner, 0.0, min(halfSize.x, halfSize.y));
            float2 p = fragCoord - halfSize;
            float d = sdRoundedBox(p, halfSize, r);
            float2 q = abs(p) - halfSize + float2(r);
            float2 sgn = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
            float2 grad = (q.x > 0.0 && q.y > 0.0)
                ? normalize(q) * sgn
                : (q.x > q.y ? float2(sgn.x, 0.0) : float2(0.0, sgn.y));
            float band = max(iRefractBand, 1.0);
            float inside = 1.0 - smoothstep(-0.5, 1.0, d);
            float edge = (1.0 - smoothstep(0.0, band, max(-d, 0.0))) * inside;
            float2 refractOffset = -grad * (edge * iRefractBand * 0.18 * iStrength);
            float2 disp = grad * (edge * iChromatic * iStrength);
            float2 minUv = float2(0.5);
            float2 maxUv = max(res - float2(0.5), float2(0.5));
            half4 base = content.eval(clamp(fragCoord + refractOffset, minUv, maxUv));
            half4 redSample = content.eval(clamp(fragCoord + refractOffset + disp, minUv, maxUv));
            half4 blueSample = content.eval(clamp(fragCoord + refractOffset - disp, minUv, maxUv));
            float dispMix = 0.42 * edge;
            half3 rgb = half3(
                mix(base.r, redSample.r, half(dispMix)),
                base.g,
                mix(base.b, blueSample.b, half(dispMix))
            );
            float specDir = clamp(dot(grad, float2(-0.72, -0.69)), 0.0, 1.0);
            float rimBand = (1.0 - smoothstep(0.0, 2.2, abs(d))) * inside;
            float gloss = (specDir * edge * 0.16 + rimBand * (0.10 + 0.20 * specDir)) * iStrength;
            half a = base.a;
            half3 lit = rgb + half3(half(gloss * float(a)));
            return half4(clamp(lit, half3(0.0), half3(a)), a);
        }
    """.trimIndent() // english-only

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    class EffectCache {
        private val shader: RuntimeShader? = runCatching { RuntimeShader(shaderSource) }.getOrNull()
        private var lastW = -1f
        private var lastH = -1f
        private var lastCorner = -1f
        private var lastStrength = -1f
        private var cached: androidx.compose.ui.graphics.RenderEffect? = null

        fun effectFor(
            width: Float,
            height: Float,
            cornerPx: Float,
            strength: Float,
            chromaticPx: Float,
            refractBandPx: Float,
        ): androidx.compose.ui.graphics.RenderEffect? {
            val s = shader ?: return null
            if (width <= 1f || height <= 1f || strength <= 0.01f) return null
            if (width == lastW && height == lastH && cornerPx == lastCorner && strength == lastStrength && cached != null) {
                return cached
            }
            return runCatching {
                s.setFloatUniform("iResolution", width, height)
                s.setFloatUniform("iCorner", cornerPx)
                s.setFloatUniform("iStrength", strength)
                s.setFloatUniform("iChromatic", chromaticPx)
                s.setFloatUniform("iRefractBand", refractBandPx)
                RenderEffect.createRuntimeShaderEffect(s, "content").asComposeRenderEffect()
            }.getOrNull().also {
                lastW = width
                lastH = height
                lastCorner = cornerPx
                lastStrength = strength
                cached = it
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Modifier.applyAgslGlassLayer(
    cornerDp: Dp,
    strength: Float,
    chromaticPx: Float,
): Modifier {
    val cache = remember { AgslLiquidGlass.EffectCache() }
    val density = LocalDensity.current
    val cornerPx = with(density) { cornerDp.toPx() }
    val bandPx = with(density) { FolioLiquid.GLASS_REFRACTION_BAND_DP.dp.toPx() }
    val lensScale = strength * (FolioLiquid.GLASS_LENS_STRENGTH * 9.0f)
    return graphicsLayer {
        renderEffect = cache.effectFor(
            width = size.width,
            height = size.height,
            cornerPx = cornerPx,
            strength = lensScale,
            chromaticPx = chromaticPx,
            refractBandPx = bandPx,
        )
    }
}

/**
 * Applies API 33+ AGSL Liquid Glass lens refraction, specular top-left rim, and faint chromatic edge dispersion
 * to floating containers (dock, search pill, folders, widget frames). Never applied to individual app icons.
 */
internal fun Modifier.liquidGlassShader(
    cornerDp: Dp = FolioRadius.LIQUID_CARD.dp,
    strength: Float = 1f,
    chromaticPx: Float = FolioLiquid.GLASS_CHROMATIC_SHIFT_PX,
): Modifier = composed {
    val lite = rememberLiteGlassMode()
    if (lite || strength <= 0.01f || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        this
    } else {
        applyAgslGlassLayer(cornerDp = cornerDp, strength = strength, chromaticPx = chromaticPx)
    }
}

/**
 * Floating container liquid-glass chrome for folders, widgets, search pills, and cards:
 * combines translucent tint, specular rim gradient, and cached GPU AGSL shader on API 33+ when Lite mode is off.
 */
internal fun Modifier.liquidContainerGlass(
    shape: Shape,
    cornerDp: Dp = FolioRadius.LIQUID_CARD.dp,
    onLight: Boolean = false,
    strength: Float = 1f,
): Modifier = composed {
    val solid = LocalSolidGlass.current
    val containerColor = when {
        solid -> FolioColors.SurfaceCard
        onLight -> FolioColors.LiquidGlassSurface
        else -> FolioColors.LiquidGlassSurfaceDark
    }
    liquidGlassShader(cornerDp = cornerDp, strength = strength)
        .background(containerColor, shape)
        .border(FolioLiquid.RIM_WIDTH.dp, FolioLiquid.specularRimBrush(), shape)
}

/*
 * my-folio mod: the liquid glass pieces added on top of upstream Folio, kept in this one file (plus ModLaunchMotion.kt) so
 * that merging an upstream release only ever touches a few one-line hooks in upstream files. Everything here draws with
 * cached brushes and graphics-layer values only: no per-frame allocation, no recomposition while animating, no blur.
 */

/**
 * The glass of a Clear icon tile: a soft vertical body, a light bloom from the top-left, and a rim that catches light on
 * the top-left edge and fades out along the sides, instead of a flat 1dp outline all the way round.
 */
internal fun Modifier.liquidGlassTile(shape: Shape, onLight: Boolean): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val w = size.width; val h = size.height
    val ink = if (onLight) Color.Black else Color.White
    val body = Brush.verticalGradient(
        if (onLight) listOf(Color.Black.copy(alpha = .08f), Color.Black.copy(alpha = .16f))
        else listOf(Color.White.copy(alpha = .28f), Color.White.copy(alpha = .11f)))
    val bloom = Brush.radialGradient(listOf(Color.White.copy(alpha = if (onLight) .28f else .22f), Color.Transparent),
        center = Offset(w * .26f, h * .16f), radius = max(w, h) * .68f)
    val stroke = max(1.1f, w / 52f)
    // iOS 27 liquid-glass rim: bright top-left specular catch fading across sides with a crisp bottom-right bounce.
    val rim = Brush.linearGradient(
        0f to FolioColors.LiquidGlassRimWarm.copy(alpha = if (onLight) .88f else .84f),
        .32f to Color.White.copy(alpha = if (onLight) .22f else .18f),
        .68f to Color.White.copy(alpha = .04f),
        1f to FolioColors.LiquidGlassRimCool.copy(alpha = if (onLight) .28f else .44f),
        start = Offset(0f, 0f), end = Offset(w, h))
    val foot = Brush.verticalGradient(0f to Color.Transparent, .72f to Color.Transparent, 1f to Color.Black.copy(alpha = if (onLight) .09f else .18f))
    val rimStroke = Stroke(stroke * 2f)
    onDrawWithContent {
        drawPath(path, body)
        drawPath(path, bloom)
        drawPath(path, foot)
        drawContent()
        clipPath(path) { drawPath(path, rim, style = rimStroke) }
    }
}

/**
 * Deeper, glossier iOS 27 liquid-glass bevel and top specular catch drawn inside rounded-square/squircle app icons.
 * Cached per size with zero per-frame allocations.
 */
internal fun Modifier.iosIconRim(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val w = size.width; val h = size.height
    val sheen = Brush.verticalGradient(
        0f to Color.White.copy(alpha = .24f),
        .24f to Color.White.copy(alpha = .07f),
        .48f to Color.Transparent,
        .84f to Color.Transparent,
        1f to Color.Black.copy(alpha = .18f),
    )
    val gloss = Brush.radialGradient(
        listOf(Color.White.copy(alpha = .16f), Color.Transparent),
        center = Offset(w * .24f, h * .12f),
        radius = max(w, h) * .62f,
    )
    val rim = Brush.linearGradient(
        0f to FolioColors.LiquidGlassRimWarm.copy(alpha = .72f),
        .28f to Color.White.copy(alpha = .20f),
        .66f to Color.White.copy(alpha = .06f),
        1f to FolioColors.LiquidGlassRimCool.copy(alpha = .44f),
        start = Offset(0f, 0f), end = Offset(w, h),
    )
    val rimStroke = Stroke(max(1.2f, w / 44f) * 2f)
    onDrawWithContent {
        drawContent()
        clipPath(path) {
            drawPath(path, sheen)
            drawPath(path, gloss)
            drawPath(path, rim, style = rimStroke)
        }
    }
}

/**
 * iOS 27 floating liquid-glass capsule for the bottom dock and Search pill:
 * dark translucent body, upper specular sheen, and crisp outer white edge highlight.
 */
internal fun Modifier.liquidDockGlass(shape: Shape, onLight: Boolean = false, strength: Float = 1f): Modifier =
    liquidGlassShader(cornerDp = FolioRadius.LIQUID_DOCK.dp, strength = strength)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply { addOutline(outline) }
            val w = size.width; val h = size.height
            val fill = Brush.verticalGradient(
                if (onLight) listOf(Color.White.copy(alpha = .54f), Color.White.copy(alpha = .38f))
                else listOf(FolioColors.LiquidDockTop.copy(alpha = .54f), FolioColors.LiquidDockBottom.copy(alpha = .66f)),
            )
            val sheen = Brush.verticalGradient(
                0f to Color.White.copy(alpha = (if (onLight) .42f else .28f) * strength),
                .36f to Color.White.copy(alpha = .05f * strength),
                1f to Color.Transparent,
            )
            val rim = Brush.linearGradient(
                0f to FolioColors.LiquidGlassRimWarm.copy(alpha = (if (onLight) .88f else .76f) * strength),
                .42f to Color.White.copy(alpha = .22f * strength),
                .78f to Color.White.copy(alpha = .14f * strength),
                1f to FolioColors.LiquidGlassRimCool.copy(alpha = (if (onLight) .60f else .48f) * strength),
                start = Offset(0f, 0f), end = Offset(w, h),
            )
            val rimStroke = Stroke(max(1.2f, 1.25.dp.toPx()) * 2f)
            onDrawWithContent {
                drawPath(path, fill)
                drawPath(path, sheen)
                drawContent()
                clipPath(path) { drawPath(path, rim, style = rimStroke) }
            }
        }

/**
 * White symbols for apps that have no monochrome layer: drawn out of the app's own coloured icon, so every app gets a
 * real Clear glyph instead of a washed-out grey copy of its icon. Runs off the main thread, once per app (cached).
 */
internal object ModGlyphs {
    private val cache = android.util.LruCache<String, Bitmap>(128)
    private val failed = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    fun cached(key: String): Bitmap? = cache.get(key)

    fun of(key: String, icon: Bitmap, size: Int = 192): Bitmap? {
        cache.get(key)?.let { return it }
        if (key in failed) return null
        val made = runCatching { synthesize(icon, size) }.getOrNull()
        if (made == null) failed.add(key) else cache.put(key, made)
        return made
    }

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** The colour most of [px] (only entries flagged in [use]) has, as a per-channel median. */
    private fun median(px: IntArray, use: BooleanArray): Int? {
        val hr = IntArray(256); val hg = IntArray(256); val hb = IntArray(256); var n = 0
        for (i in px.indices) if (use[i]) { val c = px[i]; hr[(c shr 16) and 255]++; hg[(c shr 8) and 255]++; hb[c and 255]++; n++ }
        if (n == 0) return null
        fun mid(h: IntArray): Int { var acc = 0; for (v in 0..255) { acc += h[v]; if (acc * 2 >= n) return v }; return 255 }
        return (mid(hr) shl 16) or (mid(hg) shl 8) or mid(hb)
    }

    internal fun synthesize(source: Bitmap, size: Int): Bitmap? {
        val s = 96 // work small: plenty for a glyph, and fast
        val src = Bitmap.createScaledBitmap(if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source, s, s, true)
        val px = IntArray(s * s); src.getPixels(px, 0, s, 0, 0, s, s)
        val c = (s - 1) / 2f
        // Background: what the band just inside the icon's edge looks like.
        val ring = BooleanArray(px.size); var ringOpaque = 0; var ringAll = 0
        for (y in 0 until s) for (x in 0 until s) {
            val r = sqrt((x - c) * (x - c) + (y - c) * (y - c)) / s
            if (r >= .33f && r <= .44f) { ringAll++; val i = y * s + x; if ((px[i] ushr 24) > 240) { ring[i] = true; ringOpaque++ } }
        }
        val alpha = FloatArray(px.size)
        if (ringAll > 0 && ringOpaque > ringAll * .6f) {
            val bg = median(px, ring) ?: return null
            val br = (bg shr 16) and 255; val bgG = (bg shr 8) and 255; val bb = bg and 255
            for (i in px.indices) {
                val p = px[i]; val a = (p ushr 24) / 255f
                if (a < .05f) continue
                val x = i % s; val y = i / s
                if (sqrt((x - c) * (x - c) + (y - c) * (y - c)) / s > .45f) continue // the mask's soft edge, never glyph
                val dr = ((p shr 16) and 255) - br; val dg = ((p shr 8) and 255) - bgG; val db = (p and 255) - bb
                val d = sqrt((dr * dr + dg * dg + db * db).toFloat()) / 441f
                alpha[i] = smooth(.1f, .26f, d) * a
            }
        } else {
            // Logo on a transparent background: its own shape is the glyph, unless one colour fills most of it (a badge),
            // in which case what differs from that colour is.
            val opaque = BooleanArray(px.size) { (px[it] ushr 24) > 200 }
            val count = opaque.count { it }
            if (count < 16) return null
            val fill = median(px, opaque)!!
            val fr = (fill shr 16) and 255; val fg = (fill shr 8) and 255; val fb = fill and 255
            var close = 0
            for (i in px.indices) if (opaque[i]) {
                val p = px[i]; val dr = ((p shr 16) and 255) - fr; val dg = ((p shr 8) and 255) - fg; val db = (p and 255) - fb
                if (dr * dr + dg * dg + db * db < 40 * 40) close++
            }
            val badge = close > count * .55f && count > s * s * .3f
            for (i in px.indices) {
                val p = px[i]; val a = (p ushr 24) / 255f
                if (!badge) { alpha[i] = a; continue }
                val dr = ((p shr 16) and 255) - fr; val dg = ((p shr 8) and 255) - fg; val db = (p and 255) - fb
                alpha[i] = smooth(.1f, .26f, sqrt((dr * dr + dg * dg + db * db).toFloat()) / 441f) * a
            }
        }
        // Where the glyph is; a "glyph" that covers most of the tile is a failed guess, so keep the old look for that app.
        var minX = s; var minY = s; var maxX = -1; var maxY = -1; var cover = 0f
        for (i in alpha.indices) if (alpha[i] > .25f) { val x = i % s; val y = i / s; minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y); cover += alpha[i] }
        if (maxX < 0 || cover < 6f || cover > s * s * .5f) return null
        // Frame it like a monochrome layer: centred, its longer side about half the tile.
        val gw = maxX - minX + 1; val gh = maxY - minY + 1
        val glyph = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888)
        val out = IntArray(gw * gh)
        for (y in 0 until gh) for (x in 0 until gw) {
            val a = (alpha[(y + minY) * s + x + minX] * 255f).toInt().coerceIn(0, 255)
            out[y * gw + x] = (a shl 24) or 0xFFFFFF
        }
        glyph.setPixels(out, 0, gw, 0, 0, gw, gh)
        val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val scale = size * .5f / max(gw, gh)
        val dw = gw * scale; val dh = gh * scale
        android.graphics.Canvas(result).drawBitmap(glyph, null,
            android.graphics.RectF((size - dw) / 2f, (size - dh) / 2f, (size + dw) / 2f, (size + dh) / 2f),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG))
        if (src !== source) src.recycle()
        glyph.recycle()
        return result
    }
}

/**
 * Liquid press: the surface squishes under the finger on a soft spring and, on release, overshoots a hair and settles,
 * like glass that gives a little. Reads the interaction source directly (no recomposition while pressed); scale is applied
 * in the graphics layer. Reduce Motion keeps the old behaviour (no extra motion).
 */
internal fun Modifier.liquidPress(source: InteractionSource, depth: Float = .93f): Modifier = composed {
    val reduce = modStill()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(source, reduce) {
        if (reduce) return@LaunchedEffect
        source.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> launch { scale.animateTo(depth, FolioMotion.spring(.62f to 900f)) }
                is PressInteraction.Release, is PressInteraction.Cancel ->
                    launch { scale.animateTo(1f, FolioMotion.spring(.48f to 520f)) }
            }
        }
    }
    graphicsLayer { val v = scale.value; scaleX = v; scaleY = v }
}

/**
 * Liquid touch for surfaces that handle their own gestures (widgets, native views): watches the pointer without consuming
 * it, so a touch still reaches the widget, and gives the same soft squish while a finger is down. A finger that starts
 * moving (a swipe) lets the surface spring back and lean a little the way the finger goes, then settle on release.
 */
internal fun Modifier.liquidTouch(depth: Float = .97f, lean: Float = 6f, enabled: Boolean = true): Modifier = composed {
    val reduce = modStill()
    if (reduce) return@composed this
    // Tellerium: switched off by a flag rather than by leaving the chain, so a widget picked up mid-press eases back to
    // rest instead of snapping (and its hosted view isn't re-laid out by a changed modifier chain).
    val on = androidx.compose.runtime.rememberUpdatedState(enabled)
    val scale = remember { Animatable(1f) }
    // Lean is plain state while the finger moves (no coroutine per move event) and springs home on release.
    val shiftX = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val shiftY = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val press = FolioMotion.spring<Float>(.62f to 900f)
    val release = FolioMotion.spring<Float>(.48f to 520f)
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    this.pointerInput(Unit) {
        kotlinx.coroutines.coroutineScope {
            var settle: kotlinx.coroutines.Job? = null
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent(PointerEventPass.Initial)
                    val first = down.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                    if (!on.value) continue
                    val start = first.position
                    settle?.cancel()
                    settle = launch { scale.animateTo(depth, press) }
                    val limit = lean * density
                    val slop = viewConfiguration.touchSlop
                    var scrolling = false
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == first.id } ?: break
                        if (!ch.pressed) break
                        // Picked up (a drag or edit started under the finger): let go and stop following it.
                        if (!on.value) break
                        val dx = ch.position.x - start.x; val dy = ch.position.y - start.y
                        // A finger that travels is a scroll or a swipe, not a press: let go of the squish at once so lists
                        // and pages move cleanly instead of carrying a pressed item along.
                        if (!scrolling && dx * dx + dy * dy > slop * slop) {
                            scrolling = true
                            settle?.cancel(); settle = launch { scale.animateTo(1f, release) }
                        }
                        if (limit <= 0f) continue
                        // Lean toward the finger, softly limited, so a swipe has some give without the widget sliding away.
                        shiftX.floatValue = limit * (dx / (kotlin.math.abs(dx) + limit * 6f))
                        shiftY.floatValue = limit * (dy / (kotlin.math.abs(dy) + limit * 6f))
                    }
                    settle?.cancel()
                    settle = launch {
                        launch { scale.animateTo(1f, release) }
                        val fx = shiftX.floatValue; val fy = shiftY.floatValue
                        androidx.compose.animation.core.animate(1f, 0f, animationSpec = release) { v, _ ->
                            shiftX.floatValue = fx * v; shiftY.floatValue = fy * v
                        }
                    }
                }
            }
        }
    }.graphicsLayer {
        val v = scale.value; scaleX = v; scaleY = v
        translationX = shiftX.floatValue; translationY = shiftY.floatValue
        transformOrigin = TransformOrigin.Center
    }
}

/**
 * Glossy liquid glass for Control Center tiles and modules: a top sheen, a bright rim on the upper edge that fades down
 * the sides, and a faint inner bottom glow, over whatever fill the tile already has. Off tiles get the full gloss; an
 * on (accent-filled) tile gets a lighter one so its colour stays true.
 */
internal fun Modifier.glossyGlass(shape: Shape, strength: Float = 1f): Modifier =
    liquidGlassShader(cornerDp = FolioRadius.LIQUID_CARD.dp, strength = strength)
        .drawWithCache {
            val outline: Outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply { addOutline(outline) }
            val w = size.width; val h = size.height
            val sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = .20f * strength), .42f to Color.White.copy(alpha = .03f * strength),
                1f to Color.Transparent)
            val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = .12f * strength), Color.Transparent),
                center = Offset(w * .5f, h * 1.05f), radius = max(w, h) * .72f)
            val rim = Brush.linearGradient(
                0f to FolioColors.LiquidGlassRimWarm.copy(alpha = .86f * strength),
                .35f to Color.White.copy(alpha = .26f * strength),
                .72f to Color.White.copy(alpha = .11f * strength),
                1f to FolioColors.LiquidGlassRimCool.copy(alpha = .54f * strength),
                start = Offset(0f, 0f), end = Offset(w, h))
            val rimStroke = Stroke(max(1f, 1.15.dp.toPx()) * 2f)
            onDrawWithContent {
                drawContent()
                clipPath(path) {
                    drawPath(path, sheen)
                    drawPath(path, glow)
                    drawPath(path, rim, style = rimStroke)
                }
            }
        }

/**
 * Home pages give a little while they move: a page that is part-way through a swipe sits back a few percent and comes
 * forward as it settles, so a swipe has depth instead of sliding a flat sheet. Read inside the graphics layer, so a swipe
 * only redraws one layer per page and never recomposes. Nothing changes at rest or under Reduce Motion.
 */
internal fun Modifier.swipeGive(pager: androidx.compose.foundation.pager.PagerState, page: Int, reduce: Boolean): Modifier =
    if (reduce) this else graphicsLayer {
        val away = kotlin.math.abs((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
        // Deepest half-way, back to full size at either end: 4 * away * (1 - away) peaks at 1 when away is .5.
        val s = 1f - .02f * 4f * away * (1f - away)
        scaleX = s; scaleY = s
    }

/** How much gloss a Control Center look gets: Liquid the most, Clear a softer coat, Frosted and Solid none (unchanged). */
internal fun ccGlossStrength(look: CcLook, on: Boolean = false): Float = when (look) {
    CcLook.LIQUID -> if (on) .62f else 1f
    CcLook.CLEAR -> if (on) .35f else .6f
    else -> 0f
}

internal fun Modifier.ccGloss(look: CcLook, shape: Shape, on: Boolean = false): Modifier {
    val strength = ccGlossStrength(look, on)
    return if (strength <= 0f) this else glossyGlass(shape, strength)
}

/** A control that is on: its accent, except Liquid, which lights the tile up white like iOS and puts the colour in the symbol. */
internal fun ccOnFill(look: CcLook, accent: Color): Color = if (look == CcLook.LIQUID) Color.White.copy(alpha = .94f) else accent

internal fun ccOnInk(look: CcLook, accent: Color, otherwise: Color): Color = when {
    look != CcLook.LIQUID -> otherwise
    // A white or very light accent would vanish on the white tile: use near-black then.
    accent.red + accent.green + accent.blue > 2.4f -> Color.Black.copy(alpha = .86f)
    else -> accent
}

/**
 * Tellerium: an app name under an icon that never ends in "..." against the edge. It is a touch smaller (11sp), centred
 * when it fits, and when it doesn't it starts at the left and fades out over its last few dp instead. The offscreen
 * layer the fade needs exists only for a name that is actually too long.
 */
@Composable
internal fun FadingLabel(text: String, color: Color, modifier: Modifier = Modifier) {
    val overflowState = androidx.compose.runtime.remember(text) { androidx.compose.runtime.mutableStateOf(false) }
    val overflows = overflowState.value
    androidx.compose.material3.Text(text, color = color, fontSize = 11.sp, letterSpacing = (-.1).sp, maxLines = 1, softWrap = false,
        overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
        textAlign = if (overflows) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Center,
        onTextLayout = { overflowState.value = it.hasVisualOverflow },
        modifier = modifier.fillMaxWidth().then(if (!overflows) Modifier else Modifier
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = 12.dp.toPx().coerceAtMost(size.width / 3f)
                val brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = size.width - fade, endX = size.width)
                onDrawWithContent { drawContent(); drawRect(brush, blendMode = androidx.compose.ui.graphics.BlendMode.DstOut) }
            }))
}

private val Int.sp get() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)
private val Double.sp get() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)
