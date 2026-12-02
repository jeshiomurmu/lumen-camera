package app.lumen.camera.ui.components

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.lumen.camera.ui.FocusState
import app.lumen.camera.ui.theme.Inter
import app.lumen.camera.ui.theme.LumenColors
import app.lumen.camera.ui.theme.LumenType
import app.lumen.camera.util.FrameAnalysis
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Soft drop shadow that keeps white type readable over any scene without a dark backing. */
val OverlayShadow = Shadow(Color.Black.copy(alpha = 0.95f), Offset(0f, 0.5f), 10f)

fun overlayStyle(size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Color.White) =
    TextStyle(fontFamily = Inter, color = color, fontSize = size, fontWeight = weight, shadow = OverlayShadow)

/** Lets the screen grab a tiny frame of the live preview (for blur/flip transitions). */
class ViewfinderController {
    internal var view: TextureView? = null

    /** A small (about 48 px wide) copy of what the viewfinder shows; scaled up it looks blurred. */
    fun snapshot(width: Int = 48): Bitmap? = view?.let { tv ->
        if (!tv.isAvailable || tv.width == 0) null
        else try {
            tv.getBitmap(width, (width * tv.height.toFloat() / tv.width).toInt().coerceAtLeast(8))
        } catch (_: Exception) { null }
    }
}

/**
 * Camera preview. The stream is rotated for the display and centre-cropped to fill this
 * composable (so 1:1 and Full framings show exactly what is saved). One gesture handler:
 * tap = focus/meter, long press = AE/AF lock, vertical drag after a tap = exposure,
 * pinch = zoom, horizontal swipe = change mode.
 */
@Composable
fun Viewfinder(
    previewSize: Size,
    sensorOrientation: Int,
    displayRotation: Int,
    controller: ViewfinderController,
    modifier: Modifier,
    onSurface: (SurfaceTexture?) -> Unit,
    onTap: (nx: Float, ny: Float, vx: Float, vy: Float) -> Unit,
    onLongPress: (nx: Float, ny: Float, vx: Float, vy: Float) -> Unit,
    onExposureDrag: (dyFraction: Float) -> Unit,
    onExposureDragEnd: () -> Unit,
    onPinch: (Float) -> Unit,
    onSwipe: (Int) -> Unit,
    onAnalysisFrame: (Bitmap) -> Unit,
    analysisEnabled: Boolean,
    focusActive: () -> Boolean,
) {
    var view by remember { mutableStateOf<TextureView?>(null) }
    val geo = Geo(previewSize, sensorOrientation, displayRotation)
    val currentGeo by rememberUpdatedState(geo)
    val currentOnSurface by rememberUpdatedState(onSurface)
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)
    val expDrag by rememberUpdatedState(onExposureDrag)
    val expEnd by rememberUpdatedState(onExposureDragEnd)
    val pinch by rememberUpdatedState(onPinch)
    val swipe by rememberUpdatedState(onSwipe)
    val focusOn by rememberUpdatedState(focusActive)
    Box(modifier) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            applyTransform(this@apply, currentGeo, w, h)
                            currentOnSurface(st)
                        }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            applyTransform(this@apply, currentGeo, w, h)
                        }
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            currentOnSurface(null)
                            return true
                        }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                    }
                    view = this
                    controller.view = this
                }
            },
            update = { tv -> applyTransform(tv, geo, tv.width, tv.height) },
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                val swipeMin = 64.dp.toPx()
                val slop = 10.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var pan = Offset.Zero
                    var multi = false
                    var exposure = false
                    var long = false
                    // a long press is a finger that stays put for half a second
                    try {
                        withTimeout(500) {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val pressed = ev.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) { multi = true; break }
                                pan += ev.changes.first().positionChange()
                                if (pan.getDistance() > slop) break
                            }
                        }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        long = true
                    }
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    if (long) {
                        val p = down.position
                        val (nx, ny) = toSensorUpright(p.x, p.y, w, h, currentGeo)
                        longPress(nx, ny, p.x / w, p.y / h)
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.none { it.pressed }) break
                        }
                        return@awaitEachGesture
                    }
                    // the finger may already be up (a quick tap)
                    var up = !down.pressed || currentEvent.changes.none { it.pressed }
                    while (!up) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            multi = true
                            val z = ev.calculateZoom()
                            if (z != 1f) pinch(z)
                        } else if (!multi) {
                            val d = ev.changes.first().positionChange()
                            pan += d
                            // a vertical drag while the focus square is up = exposure (sun slider)
                            if (!exposure && focusOn() && abs(pan.y) > slop && abs(pan.y) > abs(pan.x)) exposure = true
                            if (exposure) expDrag(-d.y / h)
                        }
                        ev.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                    }
                    if (exposure) { expEnd(); return@awaitEachGesture }
                    if (multi) return@awaitEachGesture
                    when {
                        abs(pan.x) > swipeMin && abs(pan.x) > 2 * abs(pan.y) -> swipe(if (pan.x < 0) 1 else -1)
                        pan.getDistance() < 24.dp.toPx() -> {
                            val p = down.position
                            val (nx, ny) = toSensorUpright(p.x, p.y, w, h, currentGeo)
                            tap(nx, ny, p.x / w, p.y / h)
                        }
                    }
                }
            },
        )
    }
    LaunchedEffect(analysisEnabled, view) {
        while (analysisEnabled) {
            delay(200)
            val tv = view ?: continue
            if (!tv.isAvailable || tv.width == 0) continue
            val w = 160
            val h = (w * tv.height.toFloat() / tv.width).toInt().coerceAtLeast(16)
            tv.getBitmap(w, h)?.let(onAnalysisFrame)
        }
    }
}

/** Preview geometry: buffer size, sensor orientation, display rotation (degrees). */
private data class Geo(val preview: Size, val sensorOrientation: Int, val displayRotation: Int)

/**
 * TextureView shows the buffer rotated for the display's natural orientation and stretched to
 * the view. Undo the stretch, rotate for the current display rotation, then scale uniformly to
 * cover the view (centre crop).
 */
private fun matrixFor(g: Geo, vw: Float, vh: Float): Matrix {
    val natPortrait = g.sensorOrientation % 180 == 90
    val aw = if (natPortrait) g.preview.height.toFloat() else g.preview.width.toFloat()
    val ah = if (natPortrait) g.preview.width.toFloat() else g.preview.height.toFloat()
    val r = g.displayRotation
    val bw = if (r % 180 == 90) ah else aw
    val bh = if (r % 180 == 90) aw else ah
    val s = maxOf(vw / bw, vh / bh)
    val cx = vw / 2f
    val cy = vh / 2f
    return Matrix().apply {
        setScale(aw / vw, ah / vh, cx, cy)
        if (r != 0) postRotate(-r.toFloat(), cx, cy)
        postScale(s, s, cx, cy)
    }
}

private fun applyTransform(tv: TextureView, g: Geo, viewW: Int, viewH: Int) {
    if (viewW == 0 || viewH == 0) return
    tv.setTransform(matrixFor(g, viewW.toFloat(), viewH.toFloat()))
}

/** View point -> normalised point in the natural-orientation upright frame (for metering). */
private fun toSensorUpright(x: Float, y: Float, vw: Float, vh: Float, g: Geo): Pair<Float, Float> {
    val inv = Matrix()
    matrixFor(g, vw, vh).invert(inv)
    val p = floatArrayOf(x, y)
    inv.mapPoints(p)
    return (p[0] / vw).coerceIn(0f, 1f) to (p[1] / vh).coerceIn(0f, 1f)
}

fun displayRotationDegrees(rotation: Int): Int = when (rotation) {
    Surface.ROTATION_90 -> 90
    Surface.ROTATION_180 -> 180
    Surface.ROTATION_270 -> 270
    else -> 0
}

/**
 * Focus square with the exposure "sun" slider beside it. Shrinks in on tap, dims after a
 * moment, stays solid with an "AE/AF LOCK" label when locked.
 */
@Composable
fun FocusIndicator(focus: FocusState?, evFraction: Float, modifier: Modifier) {
    if (focus == null) return
    val scale = remember(focus.epoch) { Animatable(1.5f) }
    var dim by remember(focus.epoch) { mutableStateOf(false) }
    LaunchedEffect(focus.epoch) {
        scale.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 500f))
        delay(1800)
        dim = true
    }
    val alpha by animateFloatAsState(if (dim && !focus.locked) 0.55f else 1f, tween(400), label = "focusDim")
    Box(modifier) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
            val c = Offset(focus.vx * size.width, focus.vy * size.height)
            val half = 38.dp.toPx() * scale.value
            val stroke = 1.5.dp.toPx()
            val col = LumenColors.Accent
            drawRect(Color.Black.copy(alpha = 0.25f), Offset(c.x - half, c.y - half + 1f), GSize(half * 2, half * 2), style = Stroke(stroke * 2))
            drawRect(col, Offset(c.x - half, c.y - half), GSize(half * 2, half * 2), style = Stroke(stroke))
            val t = 5.dp.toPx()
            drawLine(col, Offset(c.x, c.y - half), Offset(c.x, c.y - half + t), stroke)
            drawLine(col, Offset(c.x, c.y + half), Offset(c.x, c.y + half - t), stroke)
            drawLine(col, Offset(c.x - half, c.y), Offset(c.x - half + t, c.y), stroke)
            drawLine(col, Offset(c.x + half, c.y), Offset(c.x + half - t, c.y), stroke)
            // exposure slider beside the square (left side when too close to the edge)
            val sx = if (c.x + half + 26.dp.toPx() < size.width) c.x + half + 16.dp.toPx() else c.x - half - 16.dp.toPx()
            val len = half * 2.4f
            val top = c.y - len / 2
            val handleY = c.y - evFraction.coerceIn(-1f, 1f) * len / 2
            val gap = 10.dp.toPx()
            if (handleY - gap > top) drawLine(col, Offset(sx, top), Offset(sx, handleY - gap), stroke)
            if (handleY + gap < top + len) drawLine(col, Offset(sx, handleY + gap), Offset(sx, top + len), stroke)
            drawCircle(col, 4.dp.toPx(), Offset(sx, handleY))
            val r0 = 6.dp.toPx()
            val r1 = 8.dp.toPx()
            for (k in 0 until 8) {
                val a = Math.toRadians(k * 45.0)
                drawLine(
                    col,
                    Offset(sx + (r0 * cos(a)).toFloat(), handleY + (r0 * sin(a)).toFloat()),
                    Offset(sx + (r1 * cos(a)).toFloat(), handleY + (r1 * sin(a)).toFloat()),
                    stroke, cap = StrokeCap.Round,
                )
            }
        }
        if (focus.locked) {
            Text(
                "AE/AF LOCK", style = LumenType.ControlSmall.copy(color = Color.Black),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                    .background(LumenColors.Accent, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** Grid, level, frame guides, histogram, peaking/zebra/false-colour over the viewfinder. */
@Composable
fun ViewfinderOverlays(
    grid: Boolean,
    level: Boolean,
    roll: () -> Float,
    histogram: Boolean,
    analysis: FrameAnalysis?,
    modifier: Modifier,
    frameGuide: Float = 0f,
    safeArea: Int = 0,
    landscape: Boolean = false,
) {
    Box(modifier) {
        analysis?.falseColor?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        analysis?.peaking?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        analysis?.zebras?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        if (grid || frameGuide > 0f || safeArea in 1..99) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (grid) {
                    val c = Color.White.copy(alpha = 0.35f)
                    for (i in 1..2) {
                        drawLine(c, Offset(w * i / 3, 0f), Offset(w * i / 3, h), 1f)
                        drawLine(c, Offset(0f, h * i / 3), Offset(w, h * i / 3), 1f)
                    }
                }
                if (frameGuide > 0f) {
                    val vfLong = if (landscape) h else w
                    val vfShort = if (landscape) w else h
                    var gl = vfLong
                    var gs = gl / frameGuide
                    if (gs > vfShort) { gs = vfShort; gl = gs * frameGuide }
                    val gw = if (landscape) gs else gl
                    val gh = if (landscape) gl else gs
                    val l = (w - gw) / 2; val t = (h - gh) / 2
                    val shade = Color.Black.copy(alpha = 0.55f)
                    drawRect(shade, Offset(0f, 0f), GSize(w, t))
                    drawRect(shade, Offset(0f, t + gh), GSize(w, h - t - gh))
                    drawRect(shade, Offset(0f, t), GSize(l, gh))
                    drawRect(shade, Offset(l + gw, t), GSize(w - l - gw, gh))
                    drawRect(Color.White.copy(alpha = 0.8f), Offset(l, t), GSize(gw, gh), style = Stroke(1.5f))
                }
                if (safeArea in 1..99) {
                    val f = safeArea / 100f
                    drawRect(LumenColors.Accent.copy(alpha = 0.8f), Offset(w * (1 - f) / 2, h * (1 - f) / 2), GSize(w * f, h * f), style = Stroke(1.5f))
                }
            }
        }
        if (level) LevelLine(roll, Modifier.fillMaxSize())
        if (histogram && analysis != null) {
            Histogram(analysis, Modifier.align(Alignment.TopEnd).padding(10.dp).size(104.dp, 48.dp))
        }
    }
}

/** Horizon line; reads the roll in the draw phase so sensor updates never recompose. */
@Composable
private fun LevelLine(roll: () -> Float, modifier: Modifier) {
    Canvas(modifier) {
        val r = roll()
        if (abs(r) >= 30f) return@Canvas
        val w = size.width
        val h = size.height
        val ok = abs(r) < 1f
        rotate(-r, pivot = Offset(w / 2, h / 2)) {
            val c = if (ok) LumenColors.Accent else Color.White.copy(alpha = 0.85f)
            drawLine(Color.Black.copy(alpha = 0.3f), Offset(w * 0.38f, h / 2 + 1.5f), Offset(w * 0.62f, h / 2 + 1.5f), 3f)
            drawLine(c, Offset(w * 0.38f, h / 2), Offset(w * 0.62f, h / 2), if (ok) 2.5f else 1.5f)
        }
    }
}

/** Recording read-outs: timecode and audio meters. */
@Composable
fun RecordOverlay(timecode: String?, audio: FloatArray?, modifier: Modifier) {
    Box(modifier) {
        if (audio != null) AudioMeters(audio, Modifier.align(Alignment.CenterStart).padding(8.dp).size(14.dp, 110.dp))
        if (timecode != null) {
            Text(timecode, style = overlayStyle(14.sp, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
        }
    }
}

/** Two-channel peak meters, dBFS from -60 to 0 (green / yellow above -12 / red above -3). */
@Composable
fun AudioMeters(db: FloatArray, modifier: Modifier) {
    Canvas(modifier) {
        val bw = size.width / 2f
        for (ch in 0 until minOf(2, db.size)) {
            val f = ((db[ch] + 60f) / 60f).coerceIn(0f, 1f)
            val hgt = f * size.height
            val c = when {
                db[ch] > -3f -> Color(0xFFFF3B30)
                db[ch] > -12f -> Color(0xFFFFD60A)
                else -> Color(0xFF34C759)
            }
            drawRect(Color.White.copy(alpha = 0.6f), Offset(ch * bw + 1f, 0f), GSize(bw - 2f, size.height), style = Stroke(1f))
            drawRect(c, Offset(ch * bw + 1f, size.height - hgt), GSize(bw - 2f, hgt))
        }
        for (mark in listOf(-12f, -3f)) {
            val y = size.height * (1f - (mark + 60f) / 60f)
            drawLine(Color.White.copy(alpha = 0.6f), Offset(0f, y), Offset(size.width, y), 1f)
        }
    }
}

@Composable
fun Histogram(a: FrameAnalysis, modifier: Modifier) {
    Canvas(modifier) {
        val n = a.lumaHist.size
        val bw = size.width / n
        drawRect(Color.White.copy(alpha = 0.5f), Offset.Zero, size, style = Stroke(1f))
        val colors = listOf(Color(0x99FF453A), Color(0x9930D158), Color(0x990A84FF))
        a.rgbHist.forEachIndexed { ci, hist ->
            for (i in 0 until n) {
                val hgt = hist[i] * size.height
                drawRect(colors[ci], Offset(i * bw, size.height - hgt), GSize(bw, hgt))
            }
        }
        for (i in 0 until n) {
            val hgt = a.lumaHist[i] * size.height
            drawRect(Color.White.copy(alpha = 0.55f), Offset(i * bw, size.height - hgt), GSize(bw, hgt))
        }
    }
}

/** White status text with a drop shadow (no background box). */
@Composable
fun InfoText(text: String, modifier: Modifier, color: Color = Color.White) {
    Text(text, style = overlayStyle(12.sp, FontWeight.SemiBold, color), modifier = modifier)
}

private val HALO = listOf(-1f to 0f, 1f to 0f, 0f to -1f, 0f to 1.5f, 1f to 1.5f, -1f to 1.5f)

/** Shadowed icon: dark outline copies under the white glyph, so it reads on bright skies. */
@Composable
fun ShadowIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    rotation: () -> Float = { 0f },
    size: Dp = 24.dp,
) {
    Box(modifier.graphicsLayer { rotationZ = rotation() }, contentAlignment = Alignment.Center) {
        for ((dx, dy) in HALO) {
            androidx.compose.material3.Icon(icon, null, tint = Color.Black.copy(alpha = 0.28f),
                modifier = Modifier.size(size).graphicsLayer { translationX = dx.dp.toPx(); translationY = dy.dp.toPx() })
        }
        androidx.compose.material3.Icon(icon, desc, tint = tint, modifier = Modifier.size(size))
    }
}
