package app.lumen.camera.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Exposure
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lens
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Timer10
import androidx.compose.material.icons.outlined.Timer3
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.camera.camera.FlashMode
import app.lumen.camera.ui.Aspect
import app.lumen.camera.ui.Mode
import app.lumen.camera.ui.QuickControl
import app.lumen.camera.ui.ZoomStop
import app.lumen.camera.ui.theme.LocalHaptics
import app.lumen.camera.ui.theme.LumenColors
import app.lumen.camera.ui.theme.LumenType
import app.lumen.camera.ui.theme.Motion
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

// Controls float directly over the picture: white glyphs with a soft shadow, no plates.

/** Round hit target with an unbounded ripple, a press-scale and a tap haptic. */
@Composable
fun Tap(desc: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 44.dp, content: @Composable () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) Motion.PressScale else 1f, Motion.snappy(), label = "tapScale")
    val h = LocalHaptics.current
    Box(
        modifier.size(size).scale(s).clip(CircleShape)
            .clickable(src, ripple(bounded = false, radius = size / 2), onClick = { h.tap(); onClick() })
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ---- top bar ------------------------------------------------------------------------------
/**
 * Top bar: flash on the left, a centre status (night, portrait aperture, video format,
 * recording time), the control-strip chevron and settings on the right.
 */
@Composable
fun TopBar(
    flash: FlashMode,
    flashAvailable: Boolean,
    centre: @Composable () -> Unit,
    controlsOpen: Boolean,
    rotation: () -> Float,
    onFlash: () -> Unit,
    onChevron: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp)) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            if (flashAvailable) {
                Tap("Flash ${flash.name.lowercase()}", onFlash) {
                    ShadowIcon(flashIcon(flash), null, if (flash == FlashMode.OFF) Color.White else LumenColors.Accent, rotation = rotation)
                }
            } else Spacer(Modifier.size(44.dp))
        }
        Box(Modifier.align(Alignment.Center)) { centre() }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            Tap(if (controlsOpen) "Hide controls" else "Show controls", onChevron) {
                ShadowIcon(if (controlsOpen) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp, null,
                    if (controlsOpen) LumenColors.Accent else Color.White)
            }
            Tap("Settings", onSettings) { ShadowIcon(Icons.Outlined.Settings, null, Color.White, rotation = rotation) }
        }
    }
}

fun flashIcon(f: FlashMode): ImageVector = when (f) {
    FlashMode.OFF -> Icons.Outlined.FlashOff
    FlashMode.AUTO -> Icons.Outlined.FlashAuto
    FlashMode.ON -> Icons.Outlined.FlashOn
    FlashMode.TORCH -> Icons.Outlined.FlashlightOn
}

/** A small pill label in the top-bar centre (e.g. "Night", "f/2.8", "4K · 30"). */
@Composable
fun StatusPill(text: String, active: Boolean, desc: String, filled: Color? = null, onClick: (() -> Unit)? = null) {
    val bg = filled ?: if (active) LumenColors.Accent else Color.Transparent
    val fg = if (filled != null) Color.White else if (active) Color.Black else Color.White
    val h = LocalHaptics.current
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .then(if (filled == null && !active) Modifier.border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(50)) else Modifier)
            .background(bg)
            .then(if (onClick != null) Modifier.clickable { h.tap(); onClick() } else Modifier)
            .semantics { contentDescription = desc }
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, style = if (active || filled != null) LumenType.Control.copy(color = fg, fontFeatureSettings = "tnum")
            else overlayStyle(13.sp, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"))
    }
}

// ---- control strip ---------------------------------------------------------------------------
data class QuickItem(val kind: QuickControl, val icon: ImageVector, val label: String, val active: Boolean)

fun quickItems(
    mode: Mode, flash: FlashMode, night: Boolean, aspect: Aspect, timer: Int, evSteps: Int, aperture: Float,
    flashAvailable: Boolean, look: String,
): List<QuickItem> = buildList {
    if (flashAvailable) add(QuickItem(QuickControl.FLASH, flashIcon(flash), "Flash", flash != FlashMode.OFF))
    if (mode == Mode.PHOTO) add(QuickItem(QuickControl.NIGHT, Icons.Outlined.Bedtime, "Night", night))
    if (mode == Mode.PORTRAIT) add(QuickItem(QuickControl.APERTURE, Icons.Outlined.Lens, "f/%.1f".format(aperture), true))
    if (!mode.isVideo) add(QuickItem(QuickControl.ASPECT, Icons.Outlined.AspectRatio, aspect.label, aspect != Aspect.R3_4))
    if (mode.isVideo) add(QuickItem(QuickControl.FORMAT, Icons.Outlined.AspectRatio, "Format", false))
    add(QuickItem(QuickControl.EXPOSURE, Icons.Outlined.Exposure, "Exposure", evSteps != 0))
    if (!mode.isVideo) add(QuickItem(QuickControl.TIMER, if (timer == 3) Icons.Outlined.Timer3 else if (timer == 10) Icons.Outlined.Timer10 else Icons.Outlined.Timer, "Timer", timer != 0))
    add(QuickItem(QuickControl.LOOK, Icons.Outlined.Palette, look, look != "Natural"))
}

/** Row of round quick controls; the chosen one opens its options right above. */
@Composable
fun ControlStrip(items: List<QuickItem>, selected: QuickControl?, rotation: () -> Float, onSelect: (QuickControl) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        items.forEach { q ->
            val sel = q.kind == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Tap("Control ${q.kind.name.lowercase()}", { onSelect(q.kind) }, size = 46.dp) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(if (sel) Color.White else if (q.active) LumenColors.Accent.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.Icon(q.icon, null, tint = if (sel || q.active) Color.Black else Color.White,
                            modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = rotation() })
                    }
                }
                Text(q.label, style = overlayStyle(10.sp, FontWeight.SemiBold, if (q.active) LumenColors.Accent else Color.White))
            }
        }
    }
}

/** Segmented choice row used by the control strip (flash modes, aspect, timer, looks...). */
@Composable
fun <T> ChoiceRow(options: List<Pair<String, T>>, selected: T, descPrefix: String, onSelect: (T) -> Unit) {
    val h = LocalHaptics.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        options.forEach { (label, v) ->
            val sel = v == selected
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (sel) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { h.tick(); onSelect(v) }
                    .semantics { contentDescription = "$descPrefix $label" }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(label, style = overlayStyle(14.sp, if (sel) FontWeight.Bold else FontWeight.Medium, if (sel) LumenColors.Accent else Color.White))
            }
        }
    }
}

// ---- dials -------------------------------------------------------------------------------------
/**
 * Horizontal ruler dial: drag to move through [labels]; the centre mark is the value.
 * Detents tick with a haptic; ticks follow the finger between steps.
 */
@Composable
fun RulerDial(labels: List<String>, index: Int, desc: String = "Dial", onIndex: (Int) -> Unit) {
    if (labels.isEmpty()) return
    var acc by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val stepPx = with(density) { 14.dp.toPx() }
    val h = LocalHaptics.current
    val idx by rememberUpdatedState(index)
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics { contentDescription = desc },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(labels[index.coerceIn(0, labels.lastIndex)], style = overlayStyle(15.sp, FontWeight.Bold, LumenColors.Accent).copy(fontFeatureSettings = "tnum"))
        Canvas(
            Modifier.fillMaxWidth().height(32.dp).pointerInput(labels) {
                detectHorizontalDragGestures(onDragEnd = { acc = 0f }, onDragCancel = { acc = 0f }) { change, d ->
                    change.consume()
                    acc += d
                    val steps = (acc / stepPx).toInt()
                    if (steps != 0) {
                        val target = (idx - steps).coerceIn(0, labels.lastIndex)
                        acc -= steps * stepPx
                        if (target != idx) { h.tick(); onIndex(target) }
                    }
                }
            },
        ) {
            val cx = size.width / 2 + acc
            for (i in labels.indices) {
                val x = cx + (i - index) * stepPx
                if (x < 0 || x > size.width) continue
                val major = i % 3 == 0
                val top = if (major) 4f else 12f
                drawLine(Color.Black.copy(alpha = 0.3f), Offset(x, top + 1.5f), Offset(x, size.height - 2.5f), 2.5f)
                drawLine(
                    if (i == index) LumenColors.Accent else Color.White.copy(alpha = if (major) 0.95f else 0.6f),
                    Offset(x, top), Offset(x, size.height - 4f), if (i == index) 3f else 1.5f,
                )
            }
        }
    }
}

// ---- zoom ----------------------------------------------------------------------------------------
/**
 * Lens pills (.5 1× 2 5); the active one shows the exact factor. Drag sideways on the pills
 * (or long-press one) to open the zoom wheel; it closes itself 1.6 s after you let go.
 */
@Composable
fun ZoomControl(
    stops: List<ZoomStop>,
    factor: Float,
    range: ClosedFloatingPointRange<Float>,
    rotation: () -> Float,
    onStop: (ZoomStop) -> Unit,
    onFactor: (Float) -> Unit,
) {
    if (stops.isEmpty()) return
    var wheel by remember { mutableStateOf(false) }
    var lastTouch by remember { mutableIntStateOf(0) }
    LaunchedEffect(wheel, lastTouch) {
        if (wheel) { kotlinx.coroutines.delay(1600); wheel = false }
    }
    val h = LocalHaptics.current
    val f by rememberUpdatedState(factor)
    val lo = range.start.coerceAtLeast(0.1f)
    val hi = range.endInclusive.coerceAtLeast(lo + 0.01f)
    Box(
        Modifier.fillMaxWidth().height(58.dp).pointerInput(stops, lo, hi) {
            detectHorizontalDragGestures(
                onDragStart = { wheel = true; lastTouch++ },
                onDragEnd = { lastTouch++ },
                onDragCancel = { lastTouch++ },
            ) { change, d ->
                change.consume()
                // logarithmic: equal drags = equal zoom ratios
                val perPx = ln(hi / lo) / (size.width * 1.2f)
                val nf = (f * exp(-d * perPx)).coerceIn(lo, hi)
                val before = stops.count { it.factor <= f }
                val after = stops.count { it.factor <= nf }
                if (before != after) h.tick()
                onFactor(nf)
                lastTouch++
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(wheel, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) }, label = "zoomWheel") { open ->
            if (open) ZoomWheel(stops, factor, lo, hi)
            else {
                val active = stops.minByOrNull { abs(it.factor - factor) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    stops.forEach { s ->
                        val sel = s == active
                        val sz by animateFloatAsState(if (sel) 1f else 0.82f, Motion.bouncy(), label = "pill")
                        Box(
                            Modifier.size(42.dp).scale(sz).clip(CircleShape)
                                .background(Color.Black.copy(alpha = if (sel) 0.38f else 0.22f))
                                .pointerInput(s) {
                                    detectTapGestures(onTap = { h.tick(); onStop(s) }, onLongPress = { h.tap(); wheel = true; lastTouch++ })
                                }
                                .semantics { contentDescription = "Zoom ${s.label}" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (sel) zoomLabel(factor) else s.label,
                                style = LumenType.Control.copy(color = if (sel) LumenColors.Accent else Color.White, fontSize = if (sel) 13.sp else 12.sp),
                                modifier = Modifier.graphicsLayer { rotationZ = rotation() },
                            )
                        }
                    }
                }
            }
        }
    }
}

fun zoomLabel(f: Float): String = when {
    f < 1f -> "%.1f".format(f).trimStart('0') + "×"
    abs(f - f.roundToInt()) < 0.05f -> "${f.roundToInt()}×"
    else -> "%.1f×".format(f)
}

/** Zoom wheel: a log-scaled ruler with the lens stops marked; centre = current zoom. */
@Composable
private fun ZoomWheel(stops: List<ZoomStop>, factor: Float, lo: Float, hi: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics { contentDescription = "Zoom wheel" }) {
        Text(zoomLabel(factor), style = overlayStyle(15.sp, FontWeight.Bold, LumenColors.Accent))
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val span = ln(hi / lo)
            val pxPerLn = size.width * 1.2f / span
            val cx = size.width / 2
            fun xOf(v: Float) = cx + ln(v / factor) * pxPerLn
            var t = ln(lo)
            while (t <= ln(hi) + 1e-4f) {
                val x = xOf(exp(t))
                if (x in 0f..size.width) drawLine(Color.White.copy(alpha = 0.55f), Offset(x, 12f), Offset(x, size.height - 4f), 1.2f)
                t += span / 60f
            }
            stops.forEach { s ->
                val x = xOf(s.factor)
                if (x in 0f..size.width) drawLine(Color.White, Offset(x, 2f), Offset(x, size.height - 2f), 2.5f)
            }
            drawLine(LumenColors.Accent, Offset(cx, 0f), Offset(cx, size.height), 3f)
        }
    }
}

// ---- mode selector ---------------------------------------------------------------------------
/**
 * Mode names laid out with the current one centred. Tap a name, drag the row, or swipe the
 * viewfinder. The row glides with a spring and ticks once per mode.
 */
@Composable
fun ModeCarousel(modes: List<Mode>, current: Mode, enabled: Boolean, onSelect: (Mode) -> Unit, onMore: () -> Unit) {
    val density = LocalDensity.current
    val items = modes.map { it.label } + "MORE"
    val idx = modes.indexOf(current).coerceAtLeast(0)
    val itemW = 88.dp
    val stepPx = with(density) { itemW.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    val pos by animateFloatAsState(idx.toFloat(), Motion.standard(), label = "modePos")
    val h = LocalHaptics.current
    val cur by rememberUpdatedState(idx)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(40.dp).pointerInput(modes, enabled) {
            if (!enabled) return@pointerInput
            detectHorizontalDragGestures(
                onDragEnd = {
                    val target = (cur - (drag / stepPx).roundToInt()).coerceIn(0, modes.lastIndex)
                    drag = 0f
                    if (target != cur) { h.tick(); onSelect(modes[target]) }
                },
                onDragCancel = { drag = 0f },
            ) { change, d -> change.consume(); drag += d }
        },
    ) {
        val centre = with(density) { (maxWidth / 2 - itemW / 2).toPx() }
        items.forEachIndexed { i, label ->
            val sel = i == idx
            val dist = abs(i - pos + drag / stepPx)
            Box(
                Modifier.width(itemW).height(40.dp)
                    .offset { IntOffset((centre + (i - pos) * stepPx + drag).roundToInt(), 0) }
                    .graphicsLayer { alpha = (1f - dist * 0.12f).coerceIn(0.35f, 1f) }
                    .clickable(remember { MutableInteractionSource() }, null, enabled = enabled) {
                        h.tick()
                        if (i < modes.size) onSelect(modes[i]) else onMore()
                    }
                    .semantics { contentDescription = "Mode $label" },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = overlayStyle(13.sp, if (sel) FontWeight.Bold else FontWeight.SemiBold,
                    if (sel) LumenColors.Accent else Color.White).copy(letterSpacing = 0.8.sp))
            }
        }
    }
}

/** Vertical mode list for the landscape / tablet rail. */
@Composable
fun ModeColumn(modes: List<Mode>, current: Mode, enabled: Boolean, onSelect: (Mode) -> Unit, onMore: () -> Unit) {
    val h = LocalHaptics.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.End) {
        (modes.map { it to it.label } + (null to "MORE")).forEach { (m, label) ->
            val sel = m == current
            Text(
                label, style = overlayStyle(12.sp, if (sel) FontWeight.Bold else FontWeight.SemiBold, if (sel) LumenColors.Accent else Color.White)
                    .copy(letterSpacing = 0.8.sp),
                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = enabled) { h.tick(); if (m != null) onSelect(m) else onMore() }
                    .semantics { contentDescription = "Mode $label" }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
            )
        }
    }
}

// ---- shutter cluster ----------------------------------------------------------------------------
@Composable
fun ShutterCluster(
    vertical: Boolean,
    mode: Mode,
    recording: Boolean,
    busy: Boolean,
    progress: Float,
    countdown: Int,
    processing: Int,
    thumbnail: Bitmap?,
    rotation: () -> Float,
    onShutter: () -> Unit,
    onGallery: () -> Unit,
    onFlip: () -> Unit,
    flipEnabled: Boolean,
    height: Dp = 104.dp,
) {
    val thumb: @Composable () -> Unit = { Thumbnail(thumbnail, processing, recording, rotation, onGallery) }
    val shutter: @Composable () -> Unit = { ShutterButton(mode, recording, busy, progress, countdown, onShutter) }
    val flip: @Composable () -> Unit = {
        if (flipEnabled && !recording) {
            var spin by remember { mutableFloatStateOf(0f) }
            val r by animateFloatAsState(spin, Motion.standard(), label = "flipSpin")
            Tap("Switch camera", { spin += 180f; onFlip() }, size = 52.dp) {
                Box(Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(Icons.Outlined.Cameraswitch, null, tint = Color.White,
                        modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = rotation() + r })
                }
            }
        } else Spacer(Modifier.size(52.dp))
    }
    if (vertical) {
        Column(Modifier.fillMaxHeight().width(104.dp).padding(vertical = 28.dp), verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally) { flip(); shutter(); thumb() }
    } else {
        Row(Modifier.fillMaxWidth().height(height).padding(horizontal = 32.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) { thumb(); shutter(); flip() }
    }
}

/** Last capture. A new photo springs in; a ring spins while files are still being written. */
@Composable
private fun Thumbnail(bmp: Bitmap?, processing: Int, recording: Boolean, rotation: () -> Float, onClick: () -> Unit) {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(bmp) {
        if (bmp != null) { scale.snapTo(0.55f); scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f)) }
    }
    val visible by animateFloatAsState(if (recording) 0f else 1f, tween(200), label = "thumbVis")
    Box(
        Modifier.size(52.dp).graphicsLayer { alpha = visible }.clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(10.dp))
            .clickable(enabled = !recording, onClick = onClick).semantics { contentDescription = "Gallery" },
        contentAlignment = Alignment.Center,
    ) {
        bmp?.let {
            Image(it.asImageBitmap(), "Last capture",
                Modifier.size(52.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value; rotationZ = rotation() },
                contentScale = ContentScale.Crop)
        }
        if (processing > 0) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), color = LumenColors.Accent, strokeWidth = 2.dp)
        }
    }
}

/**
 * Shutter: white ring and an inner disc that presses in; red disc for video that morphs
 * into a rounded square while recording; progress arc for Night / Astro; countdown digits.
 */
@Composable
fun ShutterButton(mode: Mode, recording: Boolean, busy: Boolean, progress: Float, countdown: Int, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.86f else 1f, Motion.snappy(), label = "shutterPress")
    val morph by animateFloatAsState(if (recording) 1f else 0f, Motion.standard(), label = "recMorph")
    val h = LocalHaptics.current
    Box(
        Modifier.size(80.dp).clip(CircleShape)
            .clickable(src, null, onClick = { h.confirm(); onClick() })
            .semantics { contentDescription = "Shutter" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(80.dp)) {
            val r = size.minDimension / 2
            drawCircle(Color.Black.copy(alpha = 0.22f), r - 2.dp.toPx(), center = center + Offset(0f, 1.5f), style = Stroke(4.5.dp.toPx()))
            drawCircle(Color.White, r - 2.5.dp.toPx(), style = Stroke(4.dp.toPx()))
            if (busy && progress > 0f) {
                drawArc(LumenColors.Accent, -90f, 360f * progress.coerceIn(0f, 1f), false,
                    topLeft = Offset(2.5.dp.toPx(), 2.5.dp.toPx()),
                    size = Size(size.width - 5.dp.toPx(), size.height - 5.dp.toPx()), style = Stroke(4.dp.toPx()))
            }
            val fill = when {
                mode.isVideo -> LumenColors.Record
                mode == Mode.ASTRO -> Color(0xFFDDE3FF)
                else -> Color.White
            }
            // disc -> rounded square while recording
            val inner = r * 0.8f * press
            val side = inner * 2 * (1f - 0.42f * morph)
            val corner = side / 2 * (1f - morph) + 6.dp.toPx() * morph
            drawRoundRect(if (busy && !recording) fill.copy(alpha = 0.55f) else fill,
                topLeft = Offset(center.x - side / 2, center.y - side / 2), size = Size(side, side), cornerRadius = CornerRadius(corner))
        }
        if (countdown > 0) Text("$countdown", style = LumenType.Title.copy(color = Color.Black))
    }
}

// ---- Pro controls -------------------------------------------------------------------------------
data class ProValue(val label: String, val value: String, val auto: Boolean, val available: Boolean = true)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProChips(values: List<ProValue>, selected: String?, onSelect: (String) -> Unit, onReset: (String) -> Unit, onPresets: () -> Unit) {
    val h = LocalHaptics.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        values.forEach { v ->
            val sel = v.label == selected
            Column(
                Modifier.clip(RoundedCornerShape(10.dp))
                    .background(if (sel) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                    .combinedClickable(onClick = { h.tick(); onSelect(v.label) }, onLongClick = { h.confirm(); onReset(v.label) })
                    .semantics { contentDescription = "Pro ${v.label}" }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(v.label, style = overlayStyle(10.sp, FontWeight.SemiBold, if (sel) LumenColors.Accent else Color.White.copy(alpha = 0.85f)))
                Text(v.value, style = overlayStyle(14.sp, FontWeight.Bold,
                    when { !v.available -> Color.White.copy(alpha = 0.45f); sel || !v.auto -> LumenColors.Accent; else -> Color.White })
                    .copy(fontFeatureSettings = "tnum"))
            }
        }
        Column(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable { h.tap(); onPresets() }
                .semantics { contentDescription = "Pro presets" }.padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("PRESET", style = overlayStyle(10.sp, FontWeight.SemiBold, Color.White.copy(alpha = 0.85f)))
            Text("···", style = overlayStyle(14.sp, FontWeight.Bold))
        }
    }
}

/** Centre-screen message that fades by itself (shadowed type, no dark plate). */
@Composable
fun Hint(text: String?, modifier: Modifier) {
    AnimatedVisibility(text != null, enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.96f),
        exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.98f), modifier = modifier) {
        Text(text ?: "", style = overlayStyle(14.sp, FontWeight.SemiBold),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
    }
}
