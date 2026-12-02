package app.lumen.camera.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lumen.camera.camera.CameraCaps
import app.lumen.camera.camera.EncoderCatalog
import app.lumen.camera.camera.VideoCodec
import app.lumen.camera.camera.VideoMode
import app.lumen.camera.core.NativeCore
import app.lumen.camera.processing.AppSettings
import app.lumen.camera.processing.PhotoEngine
import app.lumen.camera.ui.theme.LocalHaptics
import app.lumen.camera.ui.theme.LumenColors
import app.lumen.camera.ui.theme.LumenType
import app.lumen.camera.ui.theme.Motion

/**
 * Settings as inset grouped lists: a home page of sections, each section a page, and each
 * multiple-choice setting its own page with a checkmark. Pages slide in from the right.
 */
private sealed interface Route {
    val title: String
    data object Home : Route { override val title = "Settings" }
    data class Section(val id: String, override val title: String) : Route
    data class Choice(
        override val title: String, val footer: String?, val options: List<Pair<String, Any>>, val selected: Any, val onPick: (Any) -> Unit,
    ) : Route
}

private val SECTIONS = listOf(
    "PHOTO" to "Photo", "VIDEO" to "Video", "PORTRAIT" to "Portrait", "CINEMA" to "Cinema tools", "ASSIST" to "Viewfinder",
    "ASTRO" to "Night sky", "GENERAL" to "Shutter & feedback", "LENSES" to "Cameras & lenses", "HARDWARE" to "Hardware report", "ABOUT" to "About",
)

@Composable
fun SettingsScreen(vm: CameraViewModel, ui: UiState, st: AppSettings, start: String? = null, onClose: () -> Unit) {
    val stack = remember(start) {
        mutableStateListOf<Route>(Route.Home).apply {
            if (start != null) SECTIONS.firstOrNull { it.first == start }?.let { add(Route.Section(it.first, it.second)) }
        }
    }
    val top = stack.last()
    val pop: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onClose() }
    val push: (Route) -> Unit = { stack.add(it) }
    BackHandler { pop() }
    Column(Modifier.fillMaxSize().background(LumenColors.Background).statusBarsPadding().semantics { contentDescription = "Settings screen" }) {
        Box(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp)) {
            if (stack.size > 1) {
                Row(
                    Modifier.align(Alignment.CenterStart).clip(RoundedCornerShape(8.dp)).clickable(onClick = pop)
                        .semantics { contentDescription = "Back" }.padding(end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, null, tint = LumenColors.Accent, modifier = Modifier.size(30.dp))
                    Text(stack[stack.lastIndex - 1].title, style = LumenType.Body.copy(color = LumenColors.Accent), maxLines = 1,
                        modifier = Modifier.widthIn(max = 110.dp))
                }
                Text(top.title, style = LumenType.Headline.copy(color = Color.White), maxLines = 1,
                    modifier = Modifier.align(Alignment.Center).widthIn(max = 180.dp))
            }
            Text(
                "Done", style = LumenType.Headline.copy(color = LumenColors.Accent),
                modifier = Modifier.align(Alignment.CenterEnd).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClose)
                    .semantics { contentDescription = "Done" }.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        AnimatedContent(
            targetState = stack.size to top,
            transitionSpec = {
                val forward = targetState.first > initialState.first
                (slideInHorizontally(Motion.offsetSpring) { if (forward) it else -it / 3 } + fadeIn(tween(160))) togetherWith
                    (slideOutHorizontally(Motion.offsetSpring) { if (forward) -it / 3 else it } + fadeOut(tween(140)))
            },
            label = "settingsNav",
        ) { (_, route) ->
            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (route is Route.Home) item("title") {
                    Text("Settings", style = LumenType.LargeTitle.copy(color = Color.White),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(start = 20.dp, top = 4.dp, bottom = 4.dp))
                }
                when (route) {
                    is Route.Home -> home(vm, ui, st, push)
                    is Route.Section -> when (route.id) {
                        "PHOTO" -> photo(vm, ui, st, push)
                        "VIDEO" -> video(vm, ui, st, push)
                        "PORTRAIT" -> portrait(vm, st, push)
                        "CINEMA" -> cinema(vm, st, push)
                        "ASSIST" -> assist(vm, st)
                        "ASTRO" -> astro(vm, ui, st, push)
                        "GENERAL" -> general(vm, st, push)
                        "LENSES" -> lenses(vm, ui)
                        "HARDWARE" -> hardware(vm)
                        "ABOUT" -> about(vm)
                    }
                    is Route.Choice -> choicePage(route, pop)
                }
            }
        }
    }
}

// ---- building blocks: inset grouped list ------------------------------------------------------------
private class Group(val rows: MutableList<@Composable () -> Unit> = mutableListOf())

private fun LazyListScope.group(key: String, header: String? = null, footer: String? = null, build: Group.() -> Unit) {
    val g = Group().apply(build)
    if (g.rows.isEmpty() && footer == null) return
    item(key) {
        Column(Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(horizontal = 16.dp)) {
            if (header != null) Text(header.uppercase(), style = LumenType.Footnote.copy(color = LumenColors.TextDim),
                modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 7.dp))
            else Spacer(Modifier.height(20.dp))
            if (g.rows.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Motion.CornerCell)).background(LumenColors.Surface)) {
                    g.rows.forEachIndexed { i, row ->
                        row()
                        if (i < g.rows.lastIndex) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = LumenColors.Separator)
                    }
                }
            }
            if (footer != null) Text(footer, style = LumenType.Footnote.copy(color = LumenColors.TextDim),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
        }
    }
}

@Composable
private fun Cell(desc: String, enabled: Boolean = true, onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(if (pressed) LumenColors.SurfacePressed else Color.Transparent)
            .then(if (onClick != null && enabled) Modifier.clickable(src, null, onClick = onClick) else Modifier)
            .semantics { contentDescription = desc }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

private fun Group.nav(title: String, value: String?, sub: String? = null, onClick: () -> Unit) {
    rows.add {
        val h = LocalHaptics.current
        Cell("Setting $title", onClick = { h.tap(); onClick() }) {
            Column(Modifier.weight(1f)) {
                Text(title, style = LumenType.Body.copy(color = Color.White))
                sub?.let { Text(it, style = LumenType.Footnote.copy(color = LumenColors.TextDim)) }
            }
            value?.let { Text(it, style = LumenType.Body.copy(color = LumenColors.TextDim), maxLines = 1, modifier = Modifier.padding(start = 8.dp)) }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = LumenColors.TextFaint, modifier = Modifier.padding(start = 4.dp).size(20.dp))
        }
    }
}

private fun Group.toggle(title: String, sub: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    rows.add {
        val h = LocalHaptics.current
        Cell("Setting $title", enabled, onClick = { h.tap(); onChange(!checked) }) {
            Column(Modifier.weight(1f)) {
                Text(title, style = LumenType.Body.copy(color = if (enabled) Color.White else LumenColors.TextFaint))
                sub?.let { Text(it, style = LumenType.Footnote.copy(color = LumenColors.TextDim)) }
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked, onCheckedChange = { h.tap(); onChange(it) }, enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = LumenColors.Good, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent,
                    uncheckedTrackColor = LumenColors.SurfaceHigh, uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent,
                ),
            )
        }
    }
}

private fun Group.action(title: String, sub: String?, color: Color = LumenColors.Accent, onClick: () -> Unit) {
    rows.add {
        val h = LocalHaptics.current
        Cell("Setting $title", onClick = { h.tap(); onClick() }) {
            Column(Modifier.weight(1f)) {
                Text(title, style = LumenType.Body.copy(color = color))
                sub?.let { Text(it, style = LumenType.Footnote.copy(color = LumenColors.TextDim)) }
            }
        }
    }
}

private fun Group.info(title: String, value: String) {
    rows.add {
        Cell("Info $title", onClick = null) {
            Text(title, style = LumenType.Subhead.copy(color = LumenColors.TextDim), modifier = Modifier.width(132.dp))
            Text(value, style = LumenType.Subhead.copy(color = Color.White), modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
    }
}

/** A setting with a fixed list of values: shows the current one, opens a checkmark page. */
private fun <T : Any> Group.pick(
    title: String, options: List<Pair<String, T>>, selected: T, push: (Route) -> Unit, footer: String? = null, sub: String? = null,
    onPick: (T) -> Unit,
) {
    val current = options.firstOrNull { it.second == selected }?.first ?: "—"
    @Suppress("UNCHECKED_CAST")
    nav(title, current, sub) { push(Route.Choice(title, footer, options, selected) { onPick(it as T) }) }
}

private fun LazyListScope.choicePage(r: Route.Choice, pop: () -> Unit) {
    group("choices", footer = r.footer) {
        r.options.forEach { (label, v) ->
            rows.add {
                val h = LocalHaptics.current
                Cell("Option $label", onClick = { h.tick(); r.onPick(v); pop() }) {
                    Text(label, style = LumenType.Body.copy(color = Color.White), modifier = Modifier.weight(1f))
                    if (v == r.selected) Icon(Icons.Outlined.Check, null, tint = LumenColors.Accent, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// ---- pages -------------------------------------------------------------------------------------------
private fun LazyListScope.home(vm: CameraViewModel, ui: UiState, st: AppSettings, push: (Route) -> Unit) {
    group("cap") {
        nav("Photo", st.photoEngine.label) { push(Route.Section("PHOTO", "Photo")) }
        nav("Video", ui.selectedVideo?.let { "${videoResLabel(it.size.width, it.size.height)} · ${it.fps}" }) { push(Route.Section("VIDEO", "Video")) }
        nav("Portrait", "ƒ %.1f".format(st.portraitAperture)) { push(Route.Section("PORTRAIT", "Portrait")) }
        nav("Night sky", "${st.astroFrames} frames") { push(Route.Section("ASTRO", "Night sky")) }
    }
    group("tools") {
        nav("Cinema tools", null) { push(Route.Section("CINEMA", "Cinema tools")) }
        nav("Viewfinder", null) { push(Route.Section("ASSIST", "Viewfinder")) }
        nav("Shutter & feedback", null) { push(Route.Section("GENERAL", "Shutter & feedback")) }
    }
    group("hw") {
        nav("Cameras & lenses", "${ui.cameras.size} found") { push(Route.Section("LENSES", "Cameras & lenses")) }
        nav("Hardware report", null) { push(Route.Section("HARDWARE", "Hardware report")) }
        nav("About Lumen", vm.appVersion) { push(Route.Section("ABOUT", "About")) }
    }
}

private fun LazyListScope.photo(vm: CameraViewModel, ui: UiState, st: AppSettings, push: (Route) -> Unit) {
    val caps = ui.current
    val noRaw = caps?.supportsRaw == false
    group("pic", "Format") {
        pick("Aspect ratio", Aspect.entries.map { it.label to it }, vm.aspect(), push) { vm.setAspect(it) }
        pick("JPEG quality", listOf("90" to 90, "95" to 95, "97" to 97, "100" to 100), st.jpegQuality, push) { v -> vm.updateSettings { it.copy(jpegQuality = v) } }
        toggle("Maximum resolution", caps?.let { if (it.ultraHighRes) "Full sensor: %.0f MP".format(it.maxResMegapixels) else "Not offered by this camera" },
            st.maxResolution, caps?.ultraHighRes == true) { v -> vm.updateSettings { it.copy(maxResolution = v) } }
        toggle("Save RAW (DNG)", if (noRaw) "Not offered by this camera" else "In Pro mode", st.saveRaw, caps?.supportsRaw == true) { v ->
            vm.updateSettings { it.copy(saveRaw = v) }
        }
        toggle("Display P3 colour", null, st.displayP3) { v -> vm.updateSettings { it.copy(displayP3 = v) } }
    }
    group("proc", "Processing",
        footer = if (noRaw) "This phone gives apps no RAW: photos use the phone's own processing; Night and Night sky merge many of its frames."
        else "Lumen RAW merge aligns a burst of RAW frames for cleaner shadows and more dynamic range. Phone processing is instant.") {
        pick("Engine", PhotoEngine.entries.map { it.label to it }, st.photoEngine, push) { v -> vm.updateSettings { it.copy(photoEngine = v) } }
        pick("Colour (RAW merge)", listOf("Natural" to NativeCore.PROFILE_NATURAL, "Vivid" to NativeCore.PROFILE_VIVID,
            "Film" to NativeCore.PROFILE_FILM, "Mono" to NativeCore.PROFILE_MONO), st.profile, push) { v -> vm.updateSettings { it.copy(profile = v) } }
        pick("Burst frames", listOf("Auto" to 0, "4" to 4, "6" to 6, "8" to 8, "10" to 10, "12" to 12, "15" to 15), st.burstFrames, push) { v ->
            vm.updateSettings { it.copy(burstFrames = v) }
        }
    }
    group("isp", "Phone processing (ISP)") {
        pick("Noise reduction", listOf("Phone default" to -1, "Off" to 0, "Fast" to 1, "High quality" to 2, "Minimal" to 3), st.ispNoiseReduction, push) { v ->
            vm.updateSettings { it.copy(ispNoiseReduction = v) }
        }
        pick("Sharpening", listOf("Phone default" to -1, "Off" to 0, "Fast" to 1, "High quality" to 2), st.ispSharpening, push) { v ->
            vm.updateSettings { it.copy(ispSharpening = v) }
        }
    }
    group("ai", "AI (optional)", footer = "Off keeps real texture. AI zoom invents detail beyond the lenses.") {
        toggle("AI denoise", "For very dark RAW merges", st.aiDenoise) { v -> vm.updateSettings { it.copy(aiDenoise = v) } }
        toggle("AI zoom", "Real-ESRGAN upscaling", st.aiZoom) { v -> vm.updateSettings { it.copy(aiZoom = v) } }
    }
}

private fun sizeLabel(m: VideoMode): String {
    val s = m.size
    val name = when {
        kotlin.math.abs(s.width.toFloat() / s.height - 4f / 3f) < 0.02f -> "Open gate"
        s.width >= 7680 -> "8K"
        s.width == 4096 -> "4K DCI"
        s.width >= 3840 -> "4K UHD"
        s.width >= 2560 -> "QHD"
        s.width >= 1920 -> "Full HD"
        s.width >= 1280 -> "HD"
        else -> ""
    }
    return "$name  ${s.width}×${s.height}".trim()
}

private fun LazyListScope.video(vm: CameraViewModel, ui: UiState, st: AppSettings, push: (Route) -> Unit) {
    val caps = ui.current
    val modes = ui.videoModes
    val sel = ui.selectedVideo
    val encoders = EncoderCatalog.encoders()
    val codecs = VideoCodec.entries.filter { c -> encoders.any { it.codec == c } }
    val maxBr = encoders.filter { it.codec == st.videoCodec }.maxOfOrNull { it.maxBitrate } ?: 0
    val rates = listOf(10, 20, 35, 50, 75, 100, 120, 150) + listOf(200, 300, 400, 600, 800).filter { it * 1_000_000 <= maxBr }
    group("fmt", "Format", footer = if (modes.isNotEmpty())
        "Up to ${modes.maxOf { it.fps }} fps on this camera. The encoder reports up to ${maxBr / 1_000_000} Mb/s; higher is tried and falls back if refused." else null) {
        if (modes.isNotEmpty() && sel != null) {
            val sizes = modes.map { it.size }.distinct()
            pick("Resolution", sizes.map { sz -> sizeLabel(modes.first { it.size == sz }) to sz }, sel.size, push) { sz ->
                val cands = modes.filter { it.size == sz }
                val m = cands.firstOrNull { it.fps == sel.fps && it.highSpeed == sel.highSpeed } ?: cands.minBy { kotlin.math.abs(it.fps - sel.fps) }
                vm.updateSettings { it.copy(videoModeKey = vm.keyOf(m)) }
            }
            val fps = modes.filter { it.size == sel.size }.sortedBy { it.fps }
            pick("Frame rate", fps.map { (if (it.highSpeed) "${it.fps} fps slow motion" else "${it.fps} fps") to vm.keyOf(it) }, vm.keyOf(sel), push) { k ->
                vm.updateSettings { it.copy(videoModeKey = k) }
            }
        }
        pick("Codec", codecs.map { it.label to it }, st.videoCodec, push) { v -> vm.updateSettings { it.copy(videoCodec = v) } }
        pick("Bitrate", listOf("Auto" to 0) + rates.map { "$it Mb/s" to it }, st.bitrateMbps, push) { v -> vm.updateSettings { it.copy(bitrateMbps = v) } }
        toggle("Constant bitrate", null, st.cbr) { v -> vm.updateSettings { it.copy(cbr = v) } }
    }
    group("look", "Picture") {
        toggle("10-bit HDR (HLG)", if (caps?.supportsHlg == true) "Rec.2020 HLG" else "Not offered by this camera", st.tenBitHlg, caps?.supportsHlg == true) { v ->
            vm.updateSettings { it.copy(tenBitHlg = v) }
        }
        toggle("Lumen Log (Pro Video)", "Flat curve for grading; export the LUT in About", st.logProfile) { v -> vm.updateSettings { it.copy(logProfile = v) } }
    }
    group("stab", "Stabilization", footer = "Gyro data saves VID_xxx.gcsv in Download/Lumen for Gyroflow, and turns in-camera stabilization off for those clips.") {
        toggle("Stabilization", if (st.gyroLog) "Off while gyro data is saved" else null, st.stabilization) { v -> vm.updateSettings { it.copy(stabilization = v) } }
        toggle("Save gyro data (Gyroflow)", null, st.gyroLog) { v -> vm.updateSettings { it.copy(gyroLog = v) } }
    }
    group("aud", "Audio") {
        toggle("Record audio", null, st.recordAudio) { v -> vm.updateSettings { it.copy(recordAudio = v) } }
        pick("Input gain", listOf(-12, -6, 0, 6, 12, 18).map { (if (it > 0) "+$it dB" else "$it dB") to it }, st.audioGainDb, push) { v ->
            vm.updateSettings { it.copy(audioGainDb = v) }
        }
        toggle("Level meters", null, st.audioMeters) { v -> vm.updateSettings { it.copy(audioMeters = v) } }
    }
}

private fun LazyListScope.portrait(vm: CameraViewModel, st: AppSettings, push: (Route) -> Unit) {
    group("ap", "Depth effect",
        footer = "Lumen finds people and pets with an open-source segmentation model (LR-ASPP) and blurs the background like a wide-aperture lens. Lower ƒ = stronger blur.") {
        pick("Aperture", listOf(1.4f, 1.8f, 2f, 2.8f, 4f, 5.6f, 8f, 11f, 16f).map { "ƒ %.1f".format(it) to it }, st.portraitAperture, push) { vm.setAperture(it) }
    }
}

private fun LazyListScope.cinema(vm: CameraViewModel, st: AppSettings, push: (Route) -> Unit) {
    group("exp", "Exposure") {
        toggle("Shutter angle", "Pro Video shows 180° instead of 1/50", st.shutterAngle) { v -> vm.updateSettings { it.copy(shutterAngle = v) } }
        pick("Flicker-free", listOf("Auto" to 0, "50 Hz" to 50, "60 Hz" to 60), st.antibanding, push, footer = "Match your mains frequency under artificial light.") { v ->
            vm.updateSettings { it.copy(antibanding = v) }
        }
        toggle("Lock white balance while recording", null, st.lockWbOnRecord) { v -> vm.updateSettings { it.copy(lockWbOnRecord = v) } }
    }
    group("mon", "Monitoring") {
        pick("Frame guide", listOf("Off" to 0f, "9:16" to 9f / 16f, "4:5" to 0.8f, "1:1" to 1f, "4:3" to 4f / 3f, "14:9" to 14f / 9f, "1.85:1" to 1.85f,
            "2:1" to 2f, "2.35:1" to 2.35f, "2.39:1" to 2.39f, "2.4:1" to 2.4f, "2.76:1" to 2.76f), st.frameGuide, push) { v ->
            vm.updateSettings { it.copy(frameGuide = v) }
        }
        pick("Safe area", listOf("Off" to 0, "80%" to 80, "90%" to 90, "93%" to 93), st.safeArea, push) { v -> vm.updateSettings { it.copy(safeArea = v) } }
        toggle("False colour", "Purple crushed · green mid grey · pink skin · red clipped", st.falseColor) { v -> vm.updateSettings { it.copy(falseColor = v) } }
        pick("Timecode", listOf("Record run" to false, "Time of day" to true), st.timecodeTod, push) { v -> vm.updateSettings { it.copy(timecodeTod = v) } }
    }
}

private fun LazyListScope.assist(vm: CameraViewModel, st: AppSettings) {
    group("ov", "Overlays") {
        toggle("Grid", null, st.grid) { v -> vm.updateSettings { it.copy(grid = v) } }
        toggle("Level", null, st.level) { v -> vm.updateSettings { it.copy(level = v) } }
        toggle("Histogram", null, st.histogram) { v -> vm.updateSettings { it.copy(histogram = v) } }
        toggle("Focus peaking", null, st.focusPeaking) { v -> vm.updateSettings { it.copy(focusPeaking = v) } }
        toggle("Zebras", "Stripes on clipped highlights", st.zebras) { v -> vm.updateSettings { it.copy(zebras = v) } }
    }
}

private fun LazyListScope.astro(vm: CameraViewModel, ui: UiState, st: AppSettings, push: (Route) -> Unit) {
    val caps = ui.current
    val manual = caps?.manualSensor == true
    group("as", "Capture",
        footer = if (manual) "Put the phone on a tripod or a steady surface." else
            "This camera does not let apps set long exposures: Night sky stacks many of its brightest frames instead.") {
        pick("Frames", listOf(10, 20, 30, 60, 100, 200).map { "$it" to it }, st.astroFrames, push) { v -> vm.updateSettings { it.copy(astroFrames = v) } }
        if (manual) {
            val maxExpS = (caps?.exposureRange?.upper ?: 1_000_000_000L) / 1e9f
            pick("Exposure per frame", listOf(0.5f, 1f, 2f, 4f, 8f, 10f, 15f, 20f, 30f).filter { it <= maxExpS + 0.01f }.map { "${it}s" to it },
                st.astroExposureS, push, footer = "This camera allows up to %.1f s.".format(maxExpS)) { v -> vm.updateSettings { it.copy(astroExposureS = v) } }
            pick("ISO", listOf(400, 800, 1600, 3200, 6400).map { "$it" to it }, st.astroIso, push) { v -> vm.updateSettings { it.copy(astroIso = v) } }
        }
    }
    if (caps?.supportsRaw == true) group("stack", "RAW stacking", footer = "Used when Photo > Engine is Lumen RAW merge.") {
        pick("Method", listOf("Sigma clip" to NativeCore.STACK_SIGMA_CLIP, "Median" to NativeCore.STACK_MEDIAN,
            "Mean" to NativeCore.STACK_MEAN, "Star trails" to NativeCore.STACK_MAXIMUM), st.astroStackMode, push) { v -> vm.updateSettings { it.copy(astroStackMode = v) } }
        toggle("Align stars", "Compensates Earth's rotation", st.astroAlign) { v -> vm.updateSettings { it.copy(astroAlign = v) } }
        pick("Dark frames", listOf("0" to 0, "5" to 5, "10" to 10), st.astroDarkFrames, push, footer = "Cover the lens when asked.") { v ->
            vm.updateSettings { it.copy(astroDarkFrames = v) }
        }
    }
}

private fun LazyListScope.general(vm: CameraViewModel, st: AppSettings, push: (Route) -> Unit) {
    group("sh", "Shooting") {
        toggle("Volume keys take photos", null, st.volumeShutter) { v -> vm.updateSettings { it.copy(volumeShutter = v) } }
        pick("Self-timer", listOf("Off" to 0, "3 s" to 3, "10 s" to 10), st.timerSeconds, push) { v -> vm.updateSettings { it.copy(timerSeconds = v) } }
    }
    group("fb", "Feedback", footer = if (vm.mustPlayShutterSound) "The shutter sound is required in your region and always plays." else null) {
        toggle("Haptics", "Clicks on dials, modes and the shutter", st.haptics) { v -> vm.updateSettings { it.copy(haptics = v) } }
        toggle("Shutter sound", null, st.shutterSound || vm.mustPlayShutterSound, !vm.mustPlayShutterSound) { v -> vm.updateSettings { it.copy(shutterSound = v) } }
    }
}

private fun LazyListScope.lenses(vm: CameraViewModel, ui: UiState) {
    val ext = ui.current?.extensions ?: emptyList()
    group("ext", "Phone camera modes",
        footer = if (ext.isEmpty()) "This camera does not offer Android camera extensions." else "Uses the phone maker's own processing for this mode.") {
        ext.forEach { e ->
            rows.add {
                val h = LocalHaptics.current
                Cell("Extension ${CameraCaps.extensionName(e)}", onClick = { h.tap(); vm.setExtension(if (ui.extension == e) null else e); vm.showSheet(Sheet.NONE) }) {
                    Text(CameraCaps.extensionName(e), style = LumenType.Body.copy(color = Color.White), modifier = Modifier.weight(1f))
                    if (ui.extension == e) Icon(Icons.Outlined.Check, null, tint = LumenColors.Accent, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    group("cams", "All cameras") {
        ui.cameras.forEach { c ->
            rows.add {
                val h = LocalHaptics.current
                Cell("Camera ${c.label}", onClick = { h.tap(); vm.selectCamera(c); vm.showSheet(Sheet.NONE) }) {
                    Text(c.label, style = LumenType.Subhead.copy(color = if (c.id == ui.current?.id) LumenColors.Accent else Color.White), modifier = Modifier.weight(1f))
                    if (c.id == ui.current?.id) Icon(Icons.Outlined.Check, null, tint = LumenColors.Accent, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

private fun LazyListScope.hardware(vm: CameraViewModel) {
    val blocks = mutableListOf<List<Pair<String, String>>>()
    var current = mutableListOf<Pair<String, String>>()
    vm.hardwareReport().forEach { (k, v) ->
        if (k.isEmpty() && v.isEmpty()) { if (current.isNotEmpty()) blocks += current; current = mutableListOf() } else current += k to v
    }
    if (current.isNotEmpty()) blocks += current
    blocks.forEachIndexed { i, b -> group("hw$i") { b.forEach { (k, v) -> info(k, v) } } }
}

private fun LazyListScope.about(vm: CameraViewModel) {
    group("ver", footer = "Lumen is open source. Photos and videos are processed on this phone; nothing is uploaded.") {
        info("Version", vm.appVersion)
        info("Imaging core", NativeCore.version())
    }
    group("tools", "Tools") {
        action("Export Log LUT", "Lumen Log → Rec.709 .cube, saved to Download/Lumen") { vm.exportLut() }
    }
    group("lic", "Open-source components") {
        info("Inter typeface", "SIL OFL 1.1")
        info("ONNX Runtime", "MIT")
        info("FFDNet denoiser", "MIT")
        info("Real-ESRGAN", "BSD-3-Clause")
        info("LR-ASPP (torchvision)", "BSD-3-Clause")
    }
}
