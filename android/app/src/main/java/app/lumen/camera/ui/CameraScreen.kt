package app.lumen.camera.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.camera.camera.CameraCaps
import app.lumen.camera.camera.Controls
import app.lumen.camera.camera.FlashMode
import app.lumen.camera.processing.AppSettings
import app.lumen.camera.ui.components.ChoiceRow
import app.lumen.camera.ui.components.ControlStrip
import app.lumen.camera.ui.components.FocusIndicator
import app.lumen.camera.ui.components.Hint
import app.lumen.camera.ui.components.InfoText
import app.lumen.camera.ui.components.ModeCarousel
import app.lumen.camera.ui.components.ModeColumn
import app.lumen.camera.ui.components.ProChips
import app.lumen.camera.ui.components.ProValue
import app.lumen.camera.ui.components.RecordOverlay
import app.lumen.camera.ui.components.RulerDial
import app.lumen.camera.ui.components.ShadowIcon
import app.lumen.camera.ui.components.ShutterCluster
import app.lumen.camera.ui.components.StatusPill
import app.lumen.camera.ui.components.Tap
import app.lumen.camera.ui.components.TopBar
import app.lumen.camera.ui.components.Viewfinder
import app.lumen.camera.ui.components.ViewfinderController
import app.lumen.camera.ui.components.ViewfinderOverlays
import app.lumen.camera.ui.components.ZoomControl
import app.lumen.camera.ui.components.displayRotationDegrees
import app.lumen.camera.ui.components.flashIcon
import app.lumen.camera.ui.components.overlayStyle
import app.lumen.camera.ui.components.quickItems
import app.lumen.camera.ui.theme.Haptics
import app.lumen.camera.ui.theme.LocalHaptics
import app.lumen.camera.ui.theme.LumenColors
import app.lumen.camera.ui.theme.Motion
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val MODES = listOf(Mode.ASTRO, Mode.PORTRAIT, Mode.PHOTO, Mode.VIDEO, Mode.PRO, Mode.PRO_VIDEO)

private val APERTURES = listOf(1.4f, 1.8f, 2f, 2.2f, 2.8f, 3.5f, 4f, 4.5f, 5.6f, 6.3f, 8f, 11f, 16f)

/** Live colour effects (CameraMetadata.CONTROL_EFFECT_MODE_*) offered as "Looks". */
private val LOOKS = listOf(0 to "Natural", 1 to "Mono", 4 to "Sepia", 8 to "Aqua", 5 to "Poster")

fun lookName(effect: Int) = LOOKS.firstOrNull { it.first == effect }?.second ?: "Natural"

@Composable
fun CameraScreen(vm: CameraViewModel) {
    val view = LocalView.current
    val haptics = remember(view) { Haptics(view) { vm.settings.value.haptics } }
    CompositionLocalProvider(LocalHaptics provides haptics) { CameraScreenContent(vm) }
}

/** Everything a layout needs, gathered once per recomposition. */
private class Env(
    val vm: CameraViewModel,
    val ui: UiState,
    val st: AppSettings,
    val processing: Int,
    val devDeg: Int,
    val displayRot: Int,
    val rotation: () -> Float,
    val controller: ViewfinderController,
    val freeze: Bitmap?,
    val freezeAlpha: () -> Float,
    val freezeFlip: () -> Float,
    val beginTransition: (flip: Boolean) -> Unit,
    val expDrag: (Float) -> Unit,
    val expEnd: () -> Unit,
)

@Composable
private fun CameraScreenContent(vm: CameraViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val st by vm.settings.collectAsStateWithLifecycle()
    val processing by vm.processing.collectAsStateWithLifecycle()
    val devDeg by vm.orientation.degrees.collectAsStateWithLifecycle()
    LocalConfiguration.current   // recompose on rotation / resize
    val view = LocalView.current
    val displayRot = displayRotationDegrees(view.display?.rotation ?: 0)
    // icons turn with the phone relative to the screen; read in the draw phase only
    val rel = ((devDeg - displayRot) % 360 + 360) % 360
    val iconRot = animateFloatAsState(-(if (rel > 180) rel - 360 else rel).toFloat(), Motion.standard(), label = "iconRot")
    val controller = remember { ViewfinderController() }
    val haptics = LocalHaptics.current

    // freeze-frame transitions (mode, lens, camera switch): tiny snapshot, shown blurred
    var freeze by remember { mutableStateOf<Bitmap?>(null) }
    var freezeEpoch by remember { mutableIntStateOf(-1) }
    var flipping by remember { mutableStateOf(false) }
    val freezeA = remember { Animatable(0f) }
    val flipA = remember { Animatable(0f) }
    LaunchedEffect(freeze) {
        if (freeze == null) return@LaunchedEffect
        freezeA.snapTo(1f)
        if (flipping) { flipA.snapTo(0f); flipA.animateTo(180f, tween(420)) }
    }
    LaunchedEffect(ui.sessionEpoch, freeze) {
        if (freeze == null) return@LaunchedEffect
        if (ui.sessionEpoch != freezeEpoch) delay(140)   // new session: let its first frames land
        else delay(3000)                                  // safety: never leave a frozen frame up
        freezeA.animateTo(0f, tween(260))
        freeze = null
    }
    val beginTransition: (Boolean) -> Unit = { flip ->
        controller.snapshot()?.let { b ->
            flipping = flip
            freezeEpoch = ui.sessionEpoch
            freeze = b
        }
    }
    // exposure via the sun slider: drag accumulates into AE steps
    var expAcc by remember { mutableFloatStateOf(0f) }
    val expDrag: (Float) -> Unit = { f ->
        val c = ui.current
        if (c != null) {
            val range = (c.aeCompRange.upper - c.aeCompRange.lower).coerceAtLeast(1)
            expAcc += f * range * 1.4f
            val steps = expAcc.toInt()
            if (steps != 0) {
                expAcc -= steps
                vm.setExposureSteps(ui.controls.evSteps + steps)
                haptics.tick()
            }
        }
    }

    val env = Env(vm, ui, st, processing, devDeg, displayRot, { iconRot.value }, controller, freeze,
        { freezeA.value }, { flipA.value }, beginTransition, expDrag, { expAcc = 0f })

    BackHandler(ui.sheet != Sheet.NONE || ui.controlsOpen || ui.focus != null) {
        when {
            ui.sheet != Sheet.NONE -> vm.showSheet(Sheet.NONE)
            ui.controlsOpen -> vm.toggleControls()
            else -> vm.clearFocus()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val wide = maxWidth > maxHeight && maxWidth >= 560.dp
        if (wide) WideLayout(env, maxWidth, maxHeight) else TallLayout(env, maxWidth, maxHeight)
        Sheets(vm, ui, st)
        AnimatedVisibility(
            ui.sheet == Sheet.SETTINGS || ui.sheet == Sheet.HARDWARE || ui.sheet == Sheet.MORE,
            enter = slideInVertically(Motion.offsetSpring) { it } + fadeIn(tween(120)),
            exit = slideOutVertically(Motion.offsetSpring) { it } + fadeOut(tween(160)),
        ) {
            SettingsScreen(vm, ui, st, start = when (ui.sheet) { Sheet.HARDWARE -> "HARDWARE"; Sheet.MORE -> "LENSES"; else -> null }) {
                vm.showSheet(Sheet.NONE)
            }
        }
        AnimatedVisibility(ui.sheet == Sheet.GALLERY, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
            GalleryScreen(onClose = { vm.showSheet(Sheet.NONE) }, onChanged = vm::refreshLastCapture)
        }
    }
}

/** Swipe / tap on a mode: snapshot first, then switch (the frozen frame bridges the gap). */
private fun Env.selectMode(m: Mode) {
    if (m == ui.mode || ui.recording || ui.busy) return
    beginTransition(false)
    vm.setMode(m)
}

// ---- portrait phones and tablets ----------------------------------------------------------------
@Composable
private fun TallLayout(e: Env, maxW: Dp, maxH: Dp) {
    val ui = e.ui
    val density = LocalDensity.current
    val statusTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val short = maxH < 700.dp
    val ratio = if (ui.mode.isVideo) {
        ui.selectedVideo?.let { it.size.width.toFloat() / it.size.height } ?: (16f / 9f)
    } else e.vm.displayRatio(e.vm.aspect())
    // tablets in portrait: the preview is limited by height, centred horizontally
    val pvW = minOf(maxW, maxH / ratio)
    val pvH = pvW * ratio
    val topBar = 52.dp
    val bottomNeed = if (short) 150.dp else 190.dp
    val top = when {
        statusTop + topBar + pvH + bottomNeed <= maxH -> statusTop + topBar     // 3:4 / 1:1: under the top bar
        pvH >= maxH - 8.dp -> 0.dp                                             // full screen
        else -> ((maxH - pvH) / 2).coerceAtMost(statusTop)                      // 9:16: just under the status bar
    }
    Box(Modifier.offset(x = (maxW - pvW) / 2, y = top).width(pvW).height(pvH)) {
        PreviewStack(e)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(
            flash = ui.controls.flash, flashAvailable = ui.current?.flash == true && !ui.recording,
            centre = { CentreStatus(e) }, controlsOpen = ui.controlsOpen, rotation = e.rotation,
            onFlash = e.vm::cycleFlash, onChevron = e.vm::toggleControls, onSettings = { e.vm.showSheet(Sheet.SETTINGS) },
        )
        StatusLine(e)
        Spacer(Modifier.weight(1f))
        BottomControls(e, short)
    }
}

// ---- landscape (large screens) and tablets -----------------------------------------------------------
@Composable
private fun WideLayout(e: Env, maxW: Dp, maxH: Dp) {
    val ui = e.ui
    val ratio = if (ui.mode.isVideo) ui.selectedVideo?.let { it.size.width.toFloat() / it.size.height } ?: (16f / 9f)
    else e.vm.displayRatio(e.vm.aspect())
    val railR = 200.dp
    val railL = 64.dp
    Row(Modifier.fillMaxSize().displayCutoutPadding()) {
        Column(
            Modifier.width(railL).fillMaxHeight().navigationBarsPadding().padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Tap("Settings", { e.vm.showSheet(Sheet.SETTINGS) }) { ShadowIcon(Icons.Outlined.Settings, null, Color.White, rotation = e.rotation) }
            if (ui.current?.flash == true && !ui.recording) {
                Tap("Flash ${ui.controls.flash.name.lowercase()}", e.vm::cycleFlash) {
                    ShadowIcon(flashIcon(ui.controls.flash), null, if (ui.controls.flash == FlashMode.OFF) Color.White else LumenColors.Accent, rotation = e.rotation)
                }
            } else Spacer(Modifier.size(44.dp))
            Tap(if (ui.controlsOpen) "Hide controls" else "Show controls", e.vm::toggleControls) {
                ShadowIcon(if (ui.controlsOpen) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp, null,
                    if (ui.controlsOpen) LumenColors.Accent else Color.White)
            }
        }
        // sized from the space actually left between the rails (display cutouts and the
        // taskbar take some of it), so the preview never slides under a rail
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val h2 = minOf(maxHeight, maxWidth / ratio)
            Box(Modifier.align(Alignment.Center).width(h2 * ratio).height(h2)) { PreviewStack(e) }
            Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CentreStatus(e) }
                StatusLine(e)
                Spacer(Modifier.weight(1f))
                BottomControls(e, short = true, showModes = false, showShutter = false)
            }
        }
        Row(Modifier.width(railR).fillMaxHeight().navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                ModeColumn(MODES, ui.mode, !ui.recording && !ui.busy, { e.selectMode(it) }) { e.vm.showSheet(Sheet.MORE) }
            }
            ShutterCluster(
                vertical = true, mode = ui.mode, recording = ui.recording, busy = ui.busy, progress = ui.progress,
                countdown = ui.countdown, processing = e.processing, thumbnail = ui.thumbnail, rotation = e.rotation,
                onShutter = e.vm::shutter, onGallery = { e.vm.showSheet(Sheet.GALLERY) },
                onFlip = { e.beginTransition(true); e.vm.flipCamera() }, flipEnabled = e.vm.canFlip(),
            )
        }
    }
}

/** Viewfinder + everything drawn over it. */
@Composable
private fun PreviewStack(e: Env) {
    val ui = e.ui
    val st = e.st
    val caps = ui.current
    val h = LocalHaptics.current
    Viewfinder(
        previewSize = ui.previewSize,
        sensorOrientation = caps?.sensorOrientation ?: 90,
        displayRotation = e.displayRot,
        controller = e.controller,
        modifier = Modifier.fillMaxSize(),
        onSurface = e.vm::onSurface,
        onTap = { nx, ny, vx, vy -> if (e.vm.ui.value.controlsOpen) e.vm.toggleControls() else e.vm.tapFocus(nx, ny, vx, vy) },
        onLongPress = { nx, ny, vx, vy -> h.confirm(); e.vm.lockFocus(nx, ny, vx, vy) },
        onExposureDrag = e.expDrag,
        onExposureDragEnd = e.expEnd,
        onPinch = e.vm::pinchZoom,
        onSwipe = { dir ->
            val i = MODES.indexOf(e.vm.ui.value.mode)
            MODES.getOrNull(i + dir)?.let { h.tick(); e.selectMode(it) }
        },
        onAnalysisFrame = e.vm::onAnalysisFrame,
        analysisEnabled = st.histogram || st.focusPeaking || st.zebras || st.falseColor,
        focusActive = { e.vm.ui.value.focus != null },
    )
    Overlays(e.vm, st, ui, e.displayRot % 180 == 90 || e.devDeg == 90 || e.devDeg == 270)
    val step = caps?.aeCompStep?.toFloat() ?: 0.33f
    val evRange = caps?.let { (it.aeCompRange.upper * step).coerceAtLeast(0.1f) } ?: 2f
    FocusIndicator(ui.focus, ui.controls.evSteps * step / evRange, Modifier.fillMaxSize())
    ui.astroPreview?.let { Image(it.asImageBitmap(), "Stacking preview", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    e.freeze?.let { b ->
        Image(
            b.asImageBitmap(), null,
            Modifier.fillMaxSize().graphicsLayer {
                alpha = e.freezeAlpha()
                val r = e.freezeFlip()
                rotationY = if (r <= 90f) r else r - 180f
                cameraDistance = 12f * density
            },
            contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low,
        )
    }
    ShutterBlink(ui.shutterTick)
}

@Composable
private fun Overlays(vm: CameraViewModel, st: AppSettings, ui: UiState, landscape: Boolean) {
    val analysis by vm.analysis.collectAsStateWithLifecycle()
    val roll = vm.orientation.roll.collectAsStateWithLifecycle()
    ViewfinderOverlays(
        st.grid, st.level, { roll.value }, st.histogram, analysis, Modifier.fillMaxSize(),
        frameGuide = if (ui.mode.isVideo || ui.mode.isPro) st.frameGuide else 0f,
        safeArea = if (ui.mode.isVideo) st.safeArea else 0,
        landscape = landscape,
    )
    if (ui.recording) {
        val rec by vm.record.collectAsStateWithLifecycle()
        RecordOverlay(rec.timecode, rec.audioDb, Modifier.fillMaxSize())
    }
}

/** Short dark blink on the viewfinder when the shutter fires (the shot is already taken). */
@Composable
private fun ShutterBlink(tick: Int) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(tick) {
        if (tick == 0) return@LaunchedEffect
        a.snapTo(0.75f)
        a.animateTo(0f, tween(150))
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = a.value }.background(Color.Black))
}

/** Centre of the top bar: recording time, or the mode's key setting as a tappable pill. */
@Composable
private fun CentreStatus(e: Env) {
    val ui = e.ui
    val vm = e.vm
    AnimatedContent(Triple(ui.recording, ui.mode, ui.night || ui.nightSuggested),
        transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) }, label = "centre") { (recording, mode, nightish) ->
        when {
            recording -> {
                val rec by vm.record.collectAsStateWithLifecycle()
                StatusPill("%02d:%02d:%02d".format(rec.seconds / 3600, (rec.seconds / 60) % 60, rec.seconds % 60) +
                    if (ui.gyroRecording) "  GYRO" else "", false, "Recording time", filled = LumenColors.Record)
            }
            mode.isVideo -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ui.selectedVideo?.let { v ->
                    StatusPill(videoResLabel(v.size.width, v.size.height), false, "Video resolution") { vm.cycleVideoResolution() }
                    StatusPill(if (v.highSpeed) "${v.fps} SLO" else "${v.fps}", false, "Video frame rate") { vm.cycleVideoFps() }
                }
            }
            mode == Mode.PORTRAIT -> StatusPill("ƒ %.1f".format(e.st.portraitAperture), ui.quick == QuickControl.APERTURE, "Portrait aperture") {
                if (!ui.controlsOpen) vm.toggleControls()
                vm.selectQuick(QuickControl.APERTURE)
            }
            mode == Mode.ASTRO -> StatusPill("Tripod · ${e.st.astroFrames} frames", false, "Astro frames") { vm.showSheet(Sheet.SETTINGS) }
            mode == Mode.PHOTO && nightish -> StatusPill("Night", ui.night, "Night mode") { vm.toggleNight() }
            mode == Mode.PRO && ui.current?.supportsRaw == true -> StatusPill("RAW", e.st.saveRaw, "RAW") {
                vm.updateSettings { it.copy(saveRaw = !it.saveRaw) }
            }
            else -> Spacer(Modifier.size(1.dp))
        }
    }
}

fun videoResLabel(w: Int, h: Int): String = when {
    w >= 7680 -> "8K"
    w >= 3840 -> "4K"
    w >= 2560 -> "QHD"
    w >= 1920 -> "HD"
    w >= 1280 -> "720p"
    else -> "${h}p"
}

@Composable
private fun StatusLine(e: Env) {
    val ui = e.ui
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (ui.mode.isPro || ui.mode == Mode.ASTRO) {
            val live by e.vm.live.collectAsStateWithLifecycle()
            InfoText("ISO ${live.iso}  ·  ${CameraCaps.formatShutter(live.exposureNs.coerceAtLeast(1))}  ·  ƒ${"%.1f".format(live.aperture)}  ·  ${live.kelvin}K",
                Modifier.padding(top = 2.dp))
        }
        if (ui.extension != null) InfoText("Phone mode: ${CameraCaps.extensionName(ui.extension)}", Modifier.padding(top = 4.dp))
        if (ui.thermalWarning) InfoText("Phone is warm — performance may be limited", Modifier.padding(top = 4.dp), LumenColors.Accent)
    }
}

/** Hint, Pro dials, quick-control options, zoom, modes / control strip, shutter. */
@Composable
private fun BottomControls(e: Env, short: Boolean, showModes: Boolean = true, showShutter: Boolean = true) {
    val ui = e.ui
    val vm = e.vm
    val st = e.st
    val caps = ui.current
    val items = quickItems(ui.mode, ui.controls.flash, ui.night, vm.aspect(), st.timerSeconds, ui.controls.evSteps, st.portraitAperture,
        caps?.flash == true, lookName(st.look))
    Hint(if (ui.busy) ui.busyText.ifEmpty { null } else ui.message, Modifier.fillMaxWidth().padding(bottom = 6.dp))
    if (ui.mode.isPro && caps != null && !ui.controlsOpen) ProPanel(vm, ui.controls, caps, ui.proParam,
        angleFps = if (ui.mode == Mode.PRO_VIDEO && st.shutterAngle) ui.selectedVideo?.fps else null)
    AnimatedVisibility(ui.controlsOpen && ui.quick != null, enter = expandVertically(tween(200)) + fadeIn(),
        exit = shrinkVertically(tween(160)) + fadeOut()) {
        QuickOptions(e)
    }
    if (!ui.controlsOpen || ui.quick == null) {
        ZoomControl(ui.zoomStops, ui.zoomFactor, vm.zoomFactorRange(), e.rotation, { stop ->
            if (stop.cameraId != ui.current?.id) e.beginTransition(false)
            vm.selectZoom(stop)
        }) { vm.setZoomFactor(it) }
    }
    if (showModes) {
        AnimatedContent(ui.controlsOpen, transitionSpec = {
            (fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 2 }) togetherWith
                (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 2 })
        }, label = "stripOrModes") { open ->
            if (open) ControlStrip(items, ui.quick, e.rotation, vm::selectQuick)
            else Box(Modifier.graphicsLayer { alpha = if (ui.recording) 0f else 1f }) {
                ModeCarousel(MODES, ui.mode, !ui.recording && !ui.busy, { e.selectMode(it) }) { vm.showSheet(Sheet.MORE) }
            }
        }
    } else if (ui.controlsOpen) {
        ControlStrip(items, ui.quick, e.rotation, vm::selectQuick)
    }
    if (showShutter) {
        ShutterCluster(
            vertical = false, mode = ui.mode, recording = ui.recording, busy = ui.busy, progress = ui.progress,
            countdown = ui.countdown, processing = e.processing, thumbnail = ui.thumbnail, rotation = e.rotation,
            onShutter = vm::shutter, onGallery = { vm.showSheet(Sheet.GALLERY) },
            onFlip = { e.beginTransition(true); vm.flipCamera() }, flipEnabled = vm.canFlip(),
            height = if (short) 92.dp else 108.dp,
        )
    }
}

/** Options for the selected quick control, shown above the strip. */
@Composable
private fun QuickOptions(e: Env) {
    val ui = e.ui
    val vm = e.vm
    val st = e.st
    val caps = ui.current
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        when (ui.quick) {
            QuickControl.FLASH -> ChoiceRow(
                if (ui.mode.isVideo) listOf("Off" to FlashMode.OFF, "Torch" to FlashMode.TORCH)
                else listOf("Off" to FlashMode.OFF, "Auto" to FlashMode.AUTO, "On" to FlashMode.ON, "Torch" to FlashMode.TORCH),
                ui.controls.flash, "Flash", vm::setFlash,
            )
            QuickControl.NIGHT -> ChoiceRow(listOf("Off" to false, "On" to true), ui.night, "Night") { if (it != ui.night) vm.toggleNight() }
            QuickControl.APERTURE -> {
                val idx = APERTURES.indexOfFirst { it >= st.portraitAperture - 0.01f }.coerceAtLeast(0)
                RulerDial(APERTURES.map { "ƒ %.1f".format(it) }, idx, "Aperture dial") { vm.setAperture(APERTURES[it]) }
            }
            QuickControl.ASPECT -> ChoiceRow(Aspect.entries.map { it.label to it }, vm.aspect(), "Aspect") { a ->
                if (a != vm.aspect()) e.beginTransition(false)
                vm.setAspect(a)
            }
            QuickControl.TIMER -> ChoiceRow(listOf("Off" to 0, "3 s" to 3, "10 s" to 10), st.timerSeconds, "Timer") { t ->
                vm.updateSettings { it.copy(timerSeconds = t) }
            }
            QuickControl.EXPOSURE -> if (caps != null) {
                val step = caps.aeCompStep.toFloat()
                val evList = (caps.aeCompRange.lower..caps.aeCompRange.upper).toList()
                RulerDial(evList.map { "%+.1f".format(it * step) }, evList.indexOf(ui.controls.evSteps).coerceAtLeast(0), "Exposure dial") { i ->
                    vm.setExposureSteps(evList[i])
                }
            }
            QuickControl.LOOK -> {
                val avail = LOOKS.filter { (fx, _) -> fx == 0 || caps?.effects?.contains(fx) == true }
                ChoiceRow(avail.map { it.second to it.first }, st.look, "Look", vm::setLook)
            }
            QuickControl.FORMAT -> {
                val modes = ui.videoModes.filter { !it.highSpeed }
                val sel = ui.selectedVideo
                if (sel != null && modes.isNotEmpty()) {
                    val sizes = modes.map { it.size }.distinct().sortedByDescending { it.width.toLong() * it.height }.take(4)
                    ChoiceRow(sizes.map { videoResLabel(it.width, it.height) to it }, sel.size, "Resolution") { sz ->
                        val m = modes.filter { it.size == sz }.minByOrNull { abs(it.fps - sel.fps) }
                        if (m != null) vm.updateSettings { it.copy(videoModeKey = vm.keyOf(m)) }
                    }
                    val rates = ui.videoModes.filter { it.size == sel.size }.sortedBy { it.fps }.take(6)
                    ChoiceRow(rates.map { (if (it.highSpeed) "${it.fps} slo" else "${it.fps}") to vm.keyOf(it) }, vm.keyOf(sel), "Frame rate") { k ->
                        vm.updateSettings { it.copy(videoModeKey = k) }
                    }
                }
            }
            null -> {}
        }
    }
}

// ---- Pro panel ----------------------------------------------------------------------------------
private val ISO_STOPS = listOf(25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600,
    2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 20000, 25600, 51200)
private val SHUTTER_STOPS: List<Long> = listOf(24000, 16000, 12000, 8000, 6000, 4000, 3000, 2000, 1500, 1000, 750, 500, 350,
    250, 180, 125, 90, 60, 45, 30, 20, 15, 10, 8, 6, 4).map { 1_000_000_000L / it } +
    listOf(0.3, 0.5, 0.8, 1.0, 1.5, 2.0, 3.0, 4.0, 6.0, 8.0, 10.0, 15.0, 20.0, 30.0).map { (it * 1e9).toLong() }

@Composable
private fun ProPanel(vm: CameraViewModel, c: Controls, caps: CameraCaps, sel: ProParam?, angleFps: Int? = null) {
    val isoList = caps.isoRange?.let { r -> ISO_STOPS.filter { it in r.lower..r.upper } } ?: emptyList()
    // Video: shutter angle (cinema convention); 180° = 1/(2·fps). Never longer than one frame.
    val angles = listOf(11.25, 22.5, 45.0, 90.0, 144.0, 172.8, 180.0, 216.0, 270.0, 360.0)
    val shList = if (angleFps != null) {
        angles.map { (it / 360.0 / angleFps * 1e9).toLong() }.filter { ns -> caps.exposureRange?.let { ns in it.lower..it.upper } ?: false }
    } else caps.exposureRange?.let { r -> SHUTTER_STOPS.filter { it in r.lower..r.upper } } ?: emptyList()
    fun shutterLabel(ns: Long) = if (angleFps != null) {
        val a = ns / 1e9 * angleFps * 360.0
        if (abs(a - a.roundToInt()) < 0.05) "${a.roundToInt()}°" else "%.1f°".format(a)
    } else CameraCaps.formatShutter(ns)
    val step = caps.aeCompStep.toFloat()
    val evList = (caps.aeCompRange.lower..caps.aeCompRange.upper).toList()
    val focusSteps = 48
    val kList = caps.cctRange?.let { r -> (r.lower..r.upper step 100).toList() } ?: (2000..10000 step 100).toList()
    fun focusLabel(d: Float) = if (d <= 0.001f) "∞" else { val m = 1f / d; if (m >= 1f) "%.1fm".format(m) else "${(m * 100).roundToInt()}cm" }
    val manual = caps.manualSensor
    val values = listOf(
        ProValue(ProParam.ISO.label, if (!manual) "—" else c.iso?.toString() ?: "A", c.iso == null, manual && isoList.isNotEmpty()),
        ProValue(ProParam.SHUTTER.label, if (!manual) "—" else c.shutterNs?.let { shutterLabel(it) } ?: "A", c.shutterNs == null, manual && shList.isNotEmpty()),
        ProValue(ProParam.EV.label, "%+.1f".format(c.evSteps * step), c.evSteps == 0),
        ProValue(ProParam.FOCUS.label, if (caps.minFocusDistance <= 0f) "—" else c.focusDiopters?.let { focusLabel(it) } ?: "AF",
            c.focusDiopters == null, caps.minFocusDistance > 0f),
        ProValue(ProParam.WB.label, c.wbKelvin?.let { "${it}K" } ?: "AWB", c.wbKelvin == null),
    )
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        when (sel) {
            ProParam.ISO -> if (isoList.isNotEmpty() && manual) {
                val labels = listOf("A") + isoList.map { it.toString() }
                val idx = c.iso?.let { v -> 1 + isoList.indexOfFirst { it >= v }.coerceAtLeast(0) } ?: 0
                RulerDial(labels, idx, "ISO dial") { i -> vm.setControls(c.copy(iso = if (i == 0) null else isoList[i - 1])) }
            } else PanelNote("This camera does not let apps set ISO. Use EV to brighten or darken.")
            ProParam.SHUTTER -> if (shList.isNotEmpty() && manual) {
                val labels = listOf("A") + shList.map { shutterLabel(it) }
                val idx = c.shutterNs?.let { v -> 1 + shList.indexOfFirst { it >= v }.coerceAtLeast(0) } ?: 0
                RulerDial(labels, idx, "Shutter dial") { i -> vm.setControls(c.copy(shutterNs = if (i == 0) null else shList[i - 1])) }
            } else PanelNote("This camera does not let apps set the shutter speed. Use EV instead.")
            ProParam.EV -> RulerDial(evList.map { "%+.1f".format(it * step) }, evList.indexOf(c.evSteps).coerceAtLeast(0), "EV dial") { i ->
                vm.setControls(c.copy(evSteps = evList[i]))
            }
            ProParam.FOCUS -> if (caps.minFocusDistance > 0f) {
                val labels = listOf("AF") + (0..focusSteps).map { focusLabel(caps.minFocusDistance * it / focusSteps) }
                val idx = c.focusDiopters?.let { 1 + (it / caps.minFocusDistance * focusSteps).roundToInt() } ?: 0
                RulerDial(labels, idx, "Focus dial") { i ->
                    vm.setControls(c.copy(focusDiopters = if (i == 0) null else caps.minFocusDistance * (i - 1) / focusSteps))
                }
            } else PanelNote("Fixed-focus lens")
            ProParam.WB -> {
                val labels = listOf("AWB") + kList.map { "${it}K" }
                val idx = c.wbKelvin?.let { v -> 1 + kList.indexOfFirst { it >= v }.coerceAtLeast(0) } ?: 0
                RulerDial(labels, idx, "White balance dial") { i -> vm.setControls(c.copy(wbKelvin = if (i == 0) null else kList[i - 1])) }
                if (c.wbKelvin != null && (caps.manualPost || caps.cctRange != null)) {
                    val tints = (-50..50 step 5).toList()
                    RulerDial(tints.map { "Tint %+d".format(it) }, tints.indexOfFirst { it >= c.wbTint }.coerceAtLeast(0), "Tint dial") { i ->
                        vm.setControls(c.copy(wbTint = tints[i]))
                    }
                }
            }
            null -> {}
        }
        ProChips(
            values, sel?.label,
            onSelect = { lbl -> vm.selectProParam(ProParam.entries.first { it.label == lbl }) },
            onReset = { lbl ->
                vm.setControls(when (lbl) {
                    ProParam.ISO.label -> c.copy(iso = null)
                    ProParam.SHUTTER.label -> c.copy(shutterNs = null)
                    ProParam.EV.label -> c.copy(evSteps = 0)
                    ProParam.FOCUS.label -> c.copy(focusDiopters = null)
                    else -> c.copy(wbKelvin = null, wbTint = 0)
                })
            },
            onPresets = { vm.showSheet(Sheet.PRESETS) },
        )
    }
}

@Composable
private fun PanelNote(t: String) = Text(t, style = overlayStyle(12.sp, FontWeight.Medium, Color.White.copy(alpha = 0.9f)),
    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), textAlign = TextAlign.Center)
