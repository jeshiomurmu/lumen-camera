package app.lumen.camera

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.camera.ui.CameraScreen
import app.lumen.camera.ui.CameraViewModel
import app.lumen.camera.ui.theme.LumenTheme

class MainActivity : ComponentActivity() {
    private val vm: CameraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockOrientationForPhones()
        // camera UI is always dark: light status / navigation icons on any system theme
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { LumenTheme { PermissionGate(vm) } }
    }

    /**
     * Phones keep the camera in portrait (the icons turn instead); tablets, foldables and
     * desktop windows follow the screen and get the side-rail layout.
     */
    private fun lockOrientationForPhones() {
        requestedOrientation = if (resources.configuration.smallestScreenWidthDp < 600)
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        lockOrientationForPhones()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    override fun onPause() {
        vm.onPause()
        super.onPause()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val shutterKey = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_CAMERA
        if (shutterKey && vm.settings.value.volumeShutter && vm.ui.value.ready) {
            if (event?.repeatCount == 0) vm.shutter()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun PermissionGate(vm: CameraViewModel) {
    val ctx = LocalContext.current
    fun granted(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    var cameraOk by remember { mutableStateOf(granted(Manifest.permission.CAMERA)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        cameraOk = res[Manifest.permission.CAMERA] == true || granted(Manifest.permission.CAMERA)
    }
    LaunchedEffect(Unit) {
        if (!cameraOk || !granted(Manifest.permission.RECORD_AUDIO)) {
            launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }
    if (cameraOk) {
        LaunchedEffect(Unit) { vm.onPermissionsGranted() }
        CameraScreen(vm)
    } else {
        Column(
            Modifier.fillMaxSize().background(Color.Black).padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Lumen", style = app.lumen.camera.ui.theme.LumenType.LargeTitle.copy(color = Color.White))
            Spacer(Modifier.height(10.dp))
            Text("Allow the camera to start shooting. Photos and videos are processed on this phone and saved to DCIM/Lumen. Nothing is uploaded.",
                style = app.lumen.camera.ui.theme.LumenType.Callout.copy(color = app.lumen.camera.ui.theme.LumenColors.TextDim), textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Text(
                "Allow camera", style = app.lumen.camera.ui.theme.LumenType.Headline.copy(color = Color.Black),
                modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .background(app.lumen.camera.ui.theme.LumenColors.Accent)
                    .clickable { launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }
                    .padding(horizontal = 28.dp, vertical = 13.dp),
            )
        }
    }
}
