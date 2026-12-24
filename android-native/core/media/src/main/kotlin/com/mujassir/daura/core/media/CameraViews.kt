package com.mujassir.daura.core.media

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle

val Context.isCameraAllowed: Boolean get() = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
val Context.isMicrophoneAllowed: Boolean get() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Opens this app's page in the phone's settings, where a permission that was refused is given. */
fun Context.openAppSettings() =
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** Asks for a permission. The answer also comes when the phone no longer shows its question. */
class Access internal constructor(private val context: Context, private val permission: String, private val launch: () -> Unit, private val answered: (Boolean) -> Unit) {
    val granted: Boolean get() = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    /** Answers at once when it was given before. */
    fun ask() = if (granted) answered(true) else launch()
}

@Composable
private fun rememberAccess(permission: String, onAnswer: (Boolean) -> Unit): Access {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onAnswer)
    return Access(context, permission, { launcher.launch(permission) }, onAnswer)
}

@Composable
fun rememberMicrophoneAccess(onAnswer: (Boolean) -> Unit): Access = rememberAccess(Manifest.permission.RECORD_AUDIO, onAnswer)

/**
 * For a setting that films a child: asked when a parent turns it on, with the parent there. When it is refused, it says how to
 * allow it later, and [onAnswer] gets false so that the setting goes off again.
 */
@Composable
fun rememberCameraAccess(onAnswer: (Boolean) -> Unit): Access {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    if (refused) AlertDialog(
        onDismissRequest = { refused = false },
        title = { Text("Daura cannot use the camera") }, text = { Text("Allow the camera for Daura in Settings, then turn this on again.") },
        confirmButton = { TextButton({ refused = false; context.openAppSettings() }) { Text("Open Settings") } },
        dismissButton = { TextButton({ refused = false }) { Text("OK") } },
    )
    return rememberAccess(Manifest.permission.CAMERA) { given -> if (!given) refused = true; onAnswer(given) }
}

/** What the camera sees, as in a mirror. Fills the space it is given. */
@Composable
fun CameraPreview(camera: LessonCamera, modifier: Modifier = Modifier) {
    val request by camera.surface.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val turned = LocalConfiguration.current
    LaunchedEffect(turned, request != null) { camera.turned(ContextCompat.getDisplayOrDefault(context).rotation) }
    // Drawn with the rest of the screen, so that its corners can be round.
    request?.let { CameraXViewfinder(it, modifier, implementationMode = ImplementationMode.EMBEDDED) }
}
