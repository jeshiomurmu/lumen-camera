package app.lumen.camera.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.camera.camera.CameraCaps
import app.lumen.camera.processing.AppSettings
import app.lumen.camera.ui.theme.LocalHaptics
import app.lumen.camera.ui.theme.LumenColors
import app.lumen.camera.ui.theme.LumenType
import app.lumen.camera.ui.theme.Motion

/** Bottom sheets over the camera (settings and the gallery are full-screen pages). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheets(vm: CameraViewModel, ui: UiState, st: AppSettings) {
    if (ui.sheet != Sheet.PRESETS) return
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { vm.showSheet(Sheet.NONE) },
        sheetState = state,
        containerColor = LumenColors.Surface,
        shape = RoundedCornerShape(topStart = Motion.CornerSheet, topEnd = Motion.CornerSheet),
    ) {
        PresetsContent(vm, ui)
    }
}

@Composable
private fun PresetsContent(vm: CameraViewModel, ui: UiState) {
    var name by remember { mutableStateOf("") }
    val h = LocalHaptics.current
    Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp).semantics { contentDescription = "Presets sheet" }) {
        Text("Pro presets", style = LumenType.Title.copy(color = Color.White))
        Text("Save the current ISO, shutter, EV, focus and white balance; tap one to load it.",
            style = LumenType.Footnote.copy(color = LumenColors.TextDim), modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Motion.CornerCell)).background(LumenColors.SurfaceHigh)) {
            if (ui.presets.isEmpty()) {
                Text("No presets yet", style = LumenType.Body.copy(color = LumenColors.TextDim), modifier = Modifier.padding(16.dp))
            }
            ui.presets.forEachIndexed { i, p ->
                Row(
                    Modifier.fillMaxWidth().clickable { h.tap(); vm.applyPreset(p) }.semantics { contentDescription = "Preset ${p.name}" }
                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = LumenType.Body.copy(color = Color.White))
                        Text(
                            listOfNotNull(p.iso?.let { "ISO $it" }, p.shutterNs?.let { CameraCaps.formatShutter(it) },
                                p.wbKelvin?.let { "${it}K" }, if (p.evSteps != 0) "EV ${p.evSteps}" else null).joinToString(" · ").ifEmpty { "Auto" },
                            style = LumenType.Footnote.copy(color = LumenColors.TextDim),
                        )
                    }
                    TextButton(onClick = { h.tap(); vm.deletePreset(p) }) { Text("Delete", style = LumenType.Subhead.copy(color = LumenColors.Destructive)) }
                }
                if (i < ui.presets.lastIndex) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = LumenColors.Separator)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, placeholder = { Text("Preset name") }, singleLine = true,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = LumenColors.Accent, cursorColor = LumenColors.Accent),
            )
            TextButton(onClick = { if (name.isNotBlank()) { h.confirm(); vm.savePreset(name.trim()); name = "" } }) {
                Text("Save", style = LumenType.Headline.copy(color = LumenColors.Accent))
            }
        }
    }
}
